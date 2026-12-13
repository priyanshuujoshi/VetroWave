use std::collections::{HashMap, VecDeque};
use std::io::{self, Read, Seek, SeekFrom};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Arc, Mutex};
use std::thread;
use std::time::Duration;

use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use cpal::{SampleFormat, StreamConfig};
use reqwest::Client;
use rubato::audioadapter_buffers::direct::InterleavedSlice;
use rubato::{Fft, FixedSync, Indexing, Resampler};
use serde::Serialize;
use symphonia::core::codecs::audio::AudioDecoderOptions;
use symphonia::core::codecs::registry::CodecRegistry;
use symphonia::core::common::Tier;
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::probe::Hint;
use symphonia::core::formats::{FormatOptions, FormatReader, SeekMode, SeekTo, TrackType};
use symphonia::core::io::{MediaSource, MediaSourceStream};
use symphonia::core::meta::MetadataOptions;
use symphonia::core::units::Time;
use symphonia_opus::OpusDecoder;
use tokio::runtime::Handle;
use url::Url;

use crate::error::YtmError;
use crate::innertube::YtmClient;
use crate::models::{PlaybackTracking, ResolvedStream, Track};

const RANGE_CHUNK_SIZE: u64 = 256 * 1024;
const MAX_CACHED_CHUNKS: usize = 64;

/// Builds a Symphonia codec registry with AAC + default codecs and pure-Rust Opus.
pub fn build_codec_registry() -> CodecRegistry {
    let mut codecs = CodecRegistry::new();
    symphonia::default::register_enabled_codecs(&mut codecs);
    codecs.register_audio_decoder_at_tier::<OpusDecoder>(Tier::Fallback);
    codecs
}

/// Seekable HTTP Range `MediaSource` that fetches 256 KiB chunks lazily and caches recent chunks.
pub struct HttpRangeSource {
    url: String,
    user_agent: String,
    http: Client,
    rt: Handle,
    total_len: Option<u64>,
    pos: u64,
    chunks: HashMap<u64, Vec<u8>>,
    chunk_order: VecDeque<u64>,
    cancel: Arc<AtomicBool>,
    pub refused_403: Arc<AtomicBool>,
}

impl HttpRangeSource {
    pub fn new(
        url: String,
        user_agent: String,
        content_length: Option<i64>,
        http: Client,
        rt: Handle,
        cancel: Arc<AtomicBool>,
        refused_403: Arc<AtomicBool>,
    ) -> Self {
        Self {
            url,
            user_agent,
            http,
            rt,
            total_len: content_length.filter(|&l| l > 0).map(|l| l as u64),
            pos: 0,
            chunks: HashMap::new(),
            chunk_order: VecDeque::new(),
            cancel,
            refused_403,
        }
    }

    fn fetch_chunk(&mut self, chunk_idx: u64) -> io::Result<Vec<u8>> {
        if let Some(cached) = self.chunks.get(&chunk_idx) {
            return Ok(cached.clone());
        }
        if self.cancel.load(Ordering::Relaxed) {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "playback cancelled"));
        }

        let start = chunk_idx * RANGE_CHUNK_SIZE;
        let end = match self.total_len {
            Some(total) if start >= total => return Ok(Vec::new()),
            Some(total) => (start + RANGE_CHUNK_SIZE - 1).min(total - 1),
            None => start + RANGE_CHUNK_SIZE - 1,
        };

        let range = format!("bytes={start}-{end}");
        let http = self.http.clone();
        let url = self.url.clone();
        let ua = self.user_agent.clone();

        let (status, content_range_total, bytes) = self.rt.block_on(async move {
            let resp = http
                .get(&url)
                .header("User-Agent", ua)
                .header("Range", range)
                .send()
                .await
                .map_err(|e| io::Error::other(e.to_string()))?;

            let status = resp.status().as_u16();
            let cr_total = resp
                .headers()
                .get("content-range")
                .and_then(|v| v.to_str().ok())
                .and_then(|s| s.rsplit('/').next())
                .and_then(|n| n.parse::<u64>().ok());
            let bytes = resp
                .bytes()
                .await
                .map_err(|e| io::Error::other(e.to_string()))?;
            Ok::<_, io::Error>((status, cr_total, bytes.to_vec()))
        })?;

        if status == 403 {
            self.refused_403.store(true, Ordering::Relaxed);
            return Err(io::Error::new(
                io::ErrorKind::PermissionDenied,
                "googlevideo returned HTTP 403",
            ));
        }
        if status == 416 {
            return Ok(Vec::new());
        }
        if !(200..300).contains(&status) {
            return Err(io::Error::other(format!("HTTP {status}")));
        }
        if self.total_len.is_none() {
            self.total_len = content_range_total;
        }

        if self.chunks.len() >= MAX_CACHED_CHUNKS {
            if let Some(oldest) = self.chunk_order.pop_front() {
                self.chunks.remove(&oldest);
            }
        }
        self.chunk_order.push_back(chunk_idx);
        self.chunks.insert(chunk_idx, bytes.clone());
        Ok(bytes)
    }
}

impl Read for HttpRangeSource {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        if buf.is_empty() {
            return Ok(0);
        }
        if let Some(total) = self.total_len {
            if self.pos >= total {
                return Ok(0);
            }
        }
        let chunk_idx = self.pos / RANGE_CHUNK_SIZE;
        let offset = (self.pos % RANGE_CHUNK_SIZE) as usize;
        let chunk = self.fetch_chunk(chunk_idx)?;
        if offset >= chunk.len() {
            return Ok(0);
        }
        let avail = chunk.len() - offset;
        let to_copy = avail.min(buf.len());
        buf[..to_copy].copy_from_slice(&chunk[offset..offset + to_copy]);
        self.pos += to_copy as u64;
        Ok(to_copy)
    }
}

impl Seek for HttpRangeSource {
    fn seek(&mut self, style: SeekFrom) -> io::Result<u64> {
        let new_pos: i64 = match style {
            SeekFrom::Start(p) => p as i64,
            SeekFrom::Current(delta) => self.pos as i64 + delta,
            SeekFrom::End(delta) => {
                let total = self.total_len.ok_or_else(|| {
                    io::Error::new(io::ErrorKind::Unsupported, "unknown stream length")
                })?;
                total as i64 + delta
            }
        };
        if new_pos < 0 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "negative seek position",
            ));
        }
        self.pos = new_pos as u64;
        Ok(self.pos)
    }
}

impl MediaSource for HttpRangeSource {
    fn is_seekable(&self) -> bool {
        self.total_len.is_some()
    }

    fn byte_len(&self) -> Option<u64> {
        self.total_len
    }
}

#[derive(Debug, Clone, PartialEq)]
pub enum M3u8Playlist {
    Master { audio_uri: String },
    Media { init_uri: Option<String>, segments: Vec<String> },
}

pub fn parse_m3u8(base_url: &str, text: &str) -> Option<M3u8Playlist> {
    let base = Url::parse(base_url).ok()?;
    let resolve = |rel: &str| -> String {
        base.join(rel.trim())
            .map(|u| u.to_string())
            .unwrap_or_else(|_| rel.trim().to_string())
    };

    if text.contains("#EXT-X-STREAM-INF") || text.contains("#EXT-X-MEDIA") {
        let mut fallback_stream: Option<String> = None;
        let mut lines = text.lines().peekable();
        while let Some(line) = lines.next() {
            let trimmed = line.trim();
            if trimmed.starts_with("#EXT-X-MEDIA:") && trimmed.contains("TYPE=AUDIO") {
                if let Some(uri) = extract_attr(trimmed, "URI") {
                    return Some(M3u8Playlist::Master {
                        audio_uri: resolve(&uri),
                    });
                }
            }
            if trimmed.starts_with("#EXT-X-STREAM-INF:") {
                if let Some(next_line) = lines.next() {
                    let candidate = next_line.trim();
                    if !candidate.is_empty() && !candidate.starts_with('#') {
                        fallback_stream.get_or_insert_with(|| resolve(candidate));
                    }
                }
            }
        }
        if let Some(uri) = fallback_stream {
            return Some(M3u8Playlist::Master { audio_uri: uri });
        }
        return None;
    }

    let mut init_uri: Option<String> = None;
    let mut segments = Vec::new();
    for line in text.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        if trimmed.starts_with("#EXT-X-MAP:") {
            if let Some(uri) = extract_attr(trimmed, "URI") {
                init_uri = Some(resolve(&uri));
            }
        } else if !trimmed.starts_with('#') {
            segments.push(resolve(trimmed));
        }
    }
    if segments.is_empty() {
        None
    } else {
        Some(M3u8Playlist::Media { init_uri, segments })
    }
}

fn extract_attr(line: &str, attr: &str) -> Option<String> {
    let needle = format!("{attr}=\"");
    let start = line.find(&needle)? + needle.len();
    let rest = &line[start..];
    let end = rest.find('"')?;
    Some(rest[..end].to_string())
}

/// Extracts raw audio elementary stream (ADTS/AAC) payload from 188-byte MPEG-TS packets.
pub fn extract_ts_audio(ts_bytes: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    let mut i = 0;
    while i + 188 <= ts_bytes.len() {
        if ts_bytes[i] != 0x47 {
            i += 1;
            continue;
        }
        let pkt = &ts_bytes[i..i + 188];
        i += 188;
        let pid = (((pkt[1] & 0x1F) as u16) << 8) | (pkt[2] as u16);
        // Skip PAT/PMT/null PIDs; keep audio elementary PIDs (typically 0x100..=0x1FF or 0x101).
        if pid == 0 || pid == 0x1FFF {
            continue;
        }
        let payload_unit_start = (pkt[1] & 0x40) != 0;
        let afc = (pkt[3] >> 4) & 0x03;
        let mut offset = 4usize;
        if afc == 2 || afc == 0 {
            continue;
        }
        if afc == 3 {
            if offset >= 188 {
                continue;
            }
            let adapt_len = pkt[offset] as usize;
            offset += 1 + adapt_len;
        }
        if offset >= 188 {
            continue;
        }
        let payload = &pkt[offset..];
        if payload_unit_start && payload.len() >= 9 && payload[0] == 0 && payload[1] == 0 && payload[2] == 1 {
            let stream_id = payload[3];
            // Audio PES stream IDs are 0xC0..=0xDF.
            if !(0xC0..=0xDF).contains(&stream_id) {
                continue;
            }
            let pes_header_len = payload[8] as usize;
            let data_start = 9 + pes_header_len;
            if data_start < payload.len() {
                out.extend_from_slice(&payload[data_start..]);
            }
        } else if !payload_unit_start {
            // Continuation of audio PES payload if it contains ADTS or audio data.
            out.extend_from_slice(payload);
        }
    }
    out
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackSnapshot {
    pub is_playing: bool,
    pub is_loading: bool,
    pub position_secs: f64,
    pub duration_secs: f64,
    pub volume: f32,
    pub codec: Option<String>,
    pub current_track: Option<Track>,
    pub error: Option<String>,
}

impl Default for PlaybackSnapshot {
    fn default() -> Self {
        Self {
            is_playing: false,
            is_loading: false,
            position_secs: 0.0,
            duration_secs: 0.0,
            volume: 0.85,
            codec: None,
            current_track: None,
            error: None,
        }
    }
}

struct SharedRing {
    samples: VecDeque<f32>,
    volume: f32,
    is_playing: bool,
    frames_played: u64,
    device_rate: u32,
    device_channels: usize,
}

enum EngineCmd {
    Load {
        track: Track,
        ytm: Arc<YtmClient>,
        rt: Handle,
        generation: u64,
    },
    SetPlaying(bool),
    Seek(f64),
    SetVolume(f32),
    Stop,
}

pub struct AudioEngine {
    tx: mpsc::Sender<EngineCmd>,
    snapshot: Arc<Mutex<PlaybackSnapshot>>,
    shared: Arc<Mutex<SharedRing>>,
    generation: Arc<std::sync::atomic::AtomicU64>,
    cancel_active: Arc<Mutex<Arc<AtomicBool>>>,
}

impl AudioEngine {
    pub fn new() -> Result<Self, YtmError> {
        let host = cpal::default_host();
        let device = host
            .default_output_device()
            .ok_or_else(|| YtmError::Audio("No default Windows audio output device found".into()))?;
        let supported = device
            .default_output_config()
            .map_err(|e| YtmError::Audio(format!("Output audio config failed: {e}")))?;

        let device_rate = supported.sample_rate();
        let device_channels = supported.channels().max(1) as usize;
        let sample_format = supported.sample_format();
        let stream_config: StreamConfig = supported.into();

        let snapshot = Arc::new(Mutex::new(PlaybackSnapshot::default()));
        let shared = Arc::new(Mutex::new(SharedRing {
            samples: VecDeque::with_capacity(device_rate as usize * device_channels * 4),
            volume: 0.85,
            is_playing: false,
            frames_played: 0,
            device_rate,
            device_channels,
        }));
        let generation = Arc::new(std::sync::atomic::AtomicU64::new(0));
        let cancel_active = Arc::new(Mutex::new(Arc::new(AtomicBool::new(false))));

        let (tx, rx) = mpsc::channel::<EngineCmd>();

        let worker_snapshot = Arc::clone(&snapshot);
        let worker_shared = Arc::clone(&shared);
        let worker_gen = Arc::clone(&generation);
        let worker_cancel = Arc::clone(&cancel_active);

        thread::Builder::new()
            .name("ytms-audio-worker".into())
            .spawn(move || {
                let _stream = match build_cpal_stream(
                    &device,
                    &stream_config,
                    sample_format,
                    Arc::clone(&worker_shared),
                    Arc::clone(&worker_snapshot),
                ) {
                    Ok(s) => {
                        let _ = s.play();
                        Some(s)
                    }
                    Err(e) => {
                        if let Ok(mut snap) = worker_snapshot.lock() {
                            snap.error = Some(e.to_string());
                        }
                        None
                    }
                };

                decoder_loop(rx, worker_shared, worker_snapshot, worker_gen, worker_cancel);
            })
            .map_err(|e| YtmError::Audio(format!("Failed to start audio thread: {e}")))?;

        Ok(Self {
            tx,
            snapshot,
            shared,
            generation,
            cancel_active,
        })
    }

    pub fn snapshot(&self) -> PlaybackSnapshot {
        self.snapshot.lock().map(|s| s.clone()).unwrap_or_default()
    }

    pub fn play_track(&self, track: Track, ytm: Arc<YtmClient>, rt: Handle) {
        let gen = self.generation.fetch_add(1, Ordering::SeqCst) + 1;
        if let Ok(guard) = self.cancel_active.lock() {
            guard.store(true, Ordering::Relaxed);
        }
        if let Ok(mut ring) = self.shared.lock() {
            ring.samples.clear();
            ring.is_playing = false;
            ring.frames_played = 0;
        }
        if let Ok(mut snap) = self.snapshot.lock() {
            snap.current_track = Some(track.clone());
            snap.duration_secs = track.duration.unwrap_or(0.0);
            snap.position_secs = 0.0;
            snap.is_loading = true;
            snap.is_playing = false;
            snap.codec = None;
            snap.error = None;
        }
        let _ = self.tx.send(EngineCmd::Load {
            track,
            ytm,
            rt,
            generation: gen,
        });
    }

    pub fn set_playing(&self, playing: bool) {
        if let Ok(mut ring) = self.shared.lock() {
            ring.is_playing = playing;
        }
        if let Ok(mut snap) = self.snapshot.lock() {
            snap.is_playing = playing;
        }
        let _ = self.tx.send(EngineCmd::SetPlaying(playing));
    }

    pub fn toggle_play(&self) -> bool {
        let next = !self.snapshot().is_playing;
        self.set_playing(next);
        next
    }

    pub fn seek(&self, seconds: f64) {
        let clamped = seconds.max(0.0);
        if let Ok(mut snap) = self.snapshot.lock() {
            let max_d = snap.duration_secs;
            snap.position_secs = if max_d > 0.0 {
                clamped.min(max_d)
            } else {
                clamped
            };
        }
        let _ = self.tx.send(EngineCmd::Seek(clamped));
    }

    pub fn set_volume(&self, volume: f32) {
        let clamped = volume.clamp(0.0, 1.0);
        if let Ok(mut ring) = self.shared.lock() {
            ring.volume = clamped;
        }
        if let Ok(mut snap) = self.snapshot.lock() {
            snap.volume = clamped;
        }
        let _ = self.tx.send(EngineCmd::SetVolume(clamped));
    }

    pub fn stop(&self) {
        self.generation.fetch_add(1, Ordering::SeqCst);
        if let Ok(guard) = self.cancel_active.lock() {
            guard.store(true, Ordering::Relaxed);
        }
        let _ = self.tx.send(EngineCmd::Stop);
    }
}

fn build_cpal_stream(
    device: &cpal::Device,
    config: &StreamConfig,
    format: SampleFormat,
    shared: Arc<Mutex<SharedRing>>,
    snapshot: Arc<Mutex<PlaybackSnapshot>>,
) -> Result<cpal::Stream, YtmError> {
    let err_snap = Arc::clone(&snapshot);
    let err_cb = move |err| {
        if let Ok(mut s) = err_snap.lock() {
            s.error = Some(format!("Audio device error: {err}"));
        }
    };

    match format {
        SampleFormat::F32 => device
            .build_output_stream(
                config.clone(),
                move |data: &mut [f32], _| fill_output::<f32>(data, &shared, &snapshot),
                err_cb,
                None,
            )
            .map_err(|e| YtmError::Audio(e.to_string())),
        SampleFormat::I16 => device
            .build_output_stream(
                config.clone(),
                move |data: &mut [i16], _| fill_output::<i16>(data, &shared, &snapshot),
                err_cb,
                None,
            )
            .map_err(|e| YtmError::Audio(e.to_string())),
        SampleFormat::U16 => device
            .build_output_stream(
                config.clone(),
                move |data: &mut [u16], _| fill_output::<u16>(data, &shared, &snapshot),
                err_cb,
                None,
            )
            .map_err(|e| YtmError::Audio(e.to_string())),
        other => Err(YtmError::Audio(format!(
            "Unsupported Windows audio sample format: {other:?}"
        ))),
    }
}

fn fill_output<T: cpal::Sample + cpal::FromSample<f32>>(
    out: &mut [T],
    shared: &Arc<Mutex<SharedRing>>,
    snapshot: &Arc<Mutex<PlaybackSnapshot>>,
) {
    let Ok(mut ring) = shared.lock() else {
        for s in out.iter_mut() {
            *s = T::EQUILIBRIUM;
        }
        return;
    };

    if !ring.is_playing || ring.samples.is_empty() {
        for s in out.iter_mut() {
            *s = T::EQUILIBRIUM;
        }
        return;
    }

    let vol = ring.volume;
    let ch = ring.device_channels.max(1);
    let mut samples_popped = 0usize;
    for slot in out.iter_mut() {
        if let Some(sample) = ring.samples.pop_front() {
            *slot = T::from_sample((sample * vol).clamp(-1.0, 1.0));
            samples_popped += 1;
        } else {
            *slot = T::EQUILIBRIUM;
        }
    }
    let frames_popped = (samples_popped / ch) as u64;
    ring.frames_played += frames_popped;
    let pos = ring.frames_played as f64 / ring.device_rate as f64;
    let rate_ended = ring.samples.is_empty();
    drop(ring);

    if let Ok(mut snap) = snapshot.try_lock() {
        snap.position_secs = if snap.duration_secs > 0.0 {
            pos.min(snap.duration_secs)
        } else {
            pos
        };
        if rate_ended && snap.duration_secs > 0.0 && pos + 0.15 >= snap.duration_secs {
            snap.is_playing = false;
        }
    }
}

struct ActiveDecoder {
    format: Box<dyn FormatReader>,
    decoder: Box<dyn symphonia::core::codecs::audio::AudioDecoder>,
    track_id: u32,
    track_channels: usize,
    time_base: Option<symphonia::core::units::TimeBase>,
    duration_secs: Option<f64>,
    resampler: Option<Fft<f32>>,
    resample_pending: Vec<f32>,
    eof: bool,
    tracking: Option<PlaybackTracking>,
    playback_reported: bool,
    ytm: Arc<YtmClient>,
    rt: Handle,
}

fn decoder_loop(
    rx: mpsc::Receiver<EngineCmd>,
    shared: Arc<Mutex<SharedRing>>,
    snapshot: Arc<Mutex<PlaybackSnapshot>>,
    generation: Arc<std::sync::atomic::AtomicU64>,
    cancel_active: Arc<Mutex<Arc<AtomicBool>>>,
) {
    let codecs = build_codec_registry();
    let mut active: Option<ActiveDecoder> = None;
    let mut active_gen: u64 = 0;

    loop {
        while let Ok(cmd) = match active {
            Some(ref d) if !d.eof => rx.try_recv().map_err(|_| mpsc::RecvTimeoutError::Timeout),
            _ => rx.recv_timeout(Duration::from_millis(50)),
        } {
            match cmd {
                EngineCmd::Load {
                    track,
                    ytm,
                    rt,
                    generation: gen,
                } => {
                    if gen != generation.load(Ordering::SeqCst) {
                        continue;
                    }
                    active = None;
                    active_gen = gen;
                    let cancel = Arc::new(AtomicBool::new(false));
                    if let Ok(mut guard) = cancel_active.lock() {
                        *guard = Arc::clone(&cancel);
                    }
                    let (device_rate, device_channels) = shared
                        .lock()
                        .map(|r| (r.device_rate, r.device_channels))
                        .unwrap_or((48000, 2));

                    match open_track_decoder(
                        &track,
                        &ytm,
                        &rt,
                        &codecs,
                        device_rate,
                        device_channels,
                        Arc::clone(&cancel),
                    ) {
                        Ok((dec, codec_name, resolved_dur)) => {
                            if gen != generation.load(Ordering::SeqCst) {
                                continue;
                            }
                            if let Ok(mut ring) = shared.lock() {
                                ring.samples.clear();
                                ring.frames_played = 0;
                                ring.is_playing = true;
                            }
                            if let Ok(mut snap) = snapshot.lock() {
                                snap.is_loading = false;
                                snap.is_playing = true;
                                snap.codec = Some(codec_name);
                                if let Some(d) = resolved_dur {
                                    if d > 0.0 {
                                        snap.duration_secs = d;
                                    }
                                }
                                snap.error = None;
                            }
                            active = Some(dec);
                        }
                        Err(e) => {
                            if gen == generation.load(Ordering::SeqCst) {
                                if let Ok(mut snap) = snapshot.lock() {
                                    snap.is_loading = false;
                                    snap.is_playing = false;
                                    snap.error = Some(e.to_string());
                                }
                            }
                        }
                    }
                }
                EngineCmd::SetPlaying(playing) => {
                    if let Ok(mut ring) = shared.lock() {
                        ring.is_playing = playing;
                    }
                }
                EngineCmd::Seek(seconds) => {
                    if let Some(ref mut dec) = active {
                        let (device_rate, _) = shared
                            .lock()
                            .map(|r| (r.device_rate, r.device_channels))
                            .unwrap_or((48000, 2));
                        let secs_whole = seconds.max(0.0).trunc() as i64;
                        let nanos = ((seconds.max(0.0).fract()) * 1_000_000_000.0)
                            .clamp(0.0, 999_999_999.0) as u32;
                        let target = Time::try_new(secs_whole, nanos).unwrap_or_default();
                        let seek_res = dec
                            .format
                            .seek(
                                SeekMode::Accurate,
                                SeekTo::Time {
                                    time: target,
                                    track_id: Some(dec.track_id),
                                },
                            )
                            .or_else(|_| {
                                dec.format.seek(
                                    SeekMode::Coarse,
                                    SeekTo::Time {
                                        time: target,
                                        track_id: Some(dec.track_id),
                                    },
                                )
                            });
                        if let Ok(seeked) = seek_res {
                            dec.decoder.reset();
                            dec.resample_pending.clear();
                            if let Some(ref mut r) = dec.resampler {
                                r.reset();
                            }
                            dec.eof = false;
                            let actual_secs = dec
                                .time_base
                                .and_then(|tb| tb.calc_time(seeked.actual_ts))
                                .map(|t| t.as_secs_f64())
                                .unwrap_or(seconds);
                            if let Ok(mut ring) = shared.lock() {
                                ring.samples.clear();
                                ring.frames_played = (actual_secs * device_rate as f64) as u64;
                            }
                        }
                    }
                }
                EngineCmd::SetVolume(vol) => {
                    if let Ok(mut ring) = shared.lock() {
                        ring.volume = vol;
                    }
                }
                EngineCmd::Stop => {
                    active = None;
                    if let Ok(mut ring) = shared.lock() {
                        ring.samples.clear();
                        ring.is_playing = false;
                        ring.frames_played = 0;
                    }
                    if let Ok(mut snap) = snapshot.lock() {
                        snap.is_playing = false;
                        snap.is_loading = false;
                        snap.position_secs = 0.0;
                    }
                }
            }
        }

        let Some(ref mut dec) = active else {
            continue;
        };
        if active_gen != generation.load(Ordering::SeqCst) {
            active = None;
            continue;
        }
        if !dec.playback_reported {
            if let Some(ref tracking) = dec.tracking {
                let (played_secs, is_playing) = shared
                    .lock()
                    .map(|r| (r.frames_played as f64 / r.device_rate.max(1) as f64, r.is_playing))
                    .unwrap_or((0.0, false));
                let threshold = dec
                    .duration_secs
                    .filter(|d| *d > 0.0)
                    .map(|d| (d / 2.0).min(30.0))
                    .unwrap_or(30.0);
                if is_playing && played_secs >= threshold {
                    dec.playback_reported = true;
                    let ytm = Arc::clone(&dec.ytm);
                    let tracking = tracking.clone();
                    dec.rt.spawn(async move {
                        let _ = ytm.report_playback(&tracking, played_secs).await;
                    });
                }
            }
        }
        if dec.eof {
            let drained = shared.lock().map(|r| r.samples.is_empty()).unwrap_or(true);
            if drained {
                if let Ok(mut ring) = shared.lock() {
                    ring.is_playing = false;
                }
                if let Ok(mut snap) = snapshot.lock() {
                    snap.is_playing = false;
                    if snap.duration_secs > 0.0 {
                        snap.position_secs = snap.duration_secs;
                    }
                }
                active = None;
            } else {
                thread::sleep(Duration::from_millis(25));
            }
            continue;
        }

        let (buffered_samples, device_rate, device_channels) = shared
            .lock()
            .map(|r| (r.samples.len(), r.device_rate, r.device_channels))
            .unwrap_or((0, 48000, 2));
        let max_buf_samples = (device_rate as usize) * device_channels * 2;
        if buffered_samples >= max_buf_samples {
            thread::sleep(Duration::from_millis(20));
            continue;
        }

        match dec.format.next_packet() {
            Ok(Some(packet)) => {
                if packet.track_id != dec.track_id {
                    continue;
                }
                if let Some(max_dur) = dec.duration_secs {
                    if let Some(tb) = dec.time_base {
                        if let Some(pkt_time) = tb.calc_time(packet.pts) {
                            if pkt_time.as_secs_f64() > max_dur + 0.5 {
                                dec.eof = true;
                                continue;
                            }
                        }
                    }
                }
                match dec.decoder.decode(&packet) {
                    Ok(audio_buf) => {
                        let mut interleaved = Vec::new();
                        audio_buf.copy_to_vec_interleaved::<f32>(&mut interleaved);
                        let mapped = map_channels(
                            &interleaved,
                            dec.track_channels,
                            device_channels,
                        );
                        let out_samples = if let Some(ref mut resampler) = dec.resampler {
                            resample_chunk(
                                resampler,
                                &mut dec.resample_pending,
                                &mapped,
                                device_channels,
                            )
                        } else {
                            mapped
                        };
                        if let Ok(mut ring) = shared.lock() {
                            ring.samples.extend(out_samples);
                        }
                    }
                    Err(SymphoniaError::DecodeError(_)) => continue,
                    Err(_) => {
                        dec.eof = true;
                    }
                }
            }
            Ok(None) => {
                dec.eof = true;
            }
            Err(SymphoniaError::IoError(ref io_err))
                if io_err.kind() == io::ErrorKind::UnexpectedEof =>
            {
                dec.eof = true;
            }
            Err(e) => {
                if let Ok(mut snap) = snapshot.lock() {
                    snap.error = Some(format!("Stream decode error: {e}"));
                }
                dec.eof = true;
            }
        }
    }
}

fn open_track_decoder(
    track: &Track,
    ytm: &Arc<YtmClient>,
    rt: &Handle,
    codecs: &CodecRegistry,
    device_rate: u32,
    device_channels: usize,
    cancel: Arc<AtomicBool>,
) -> Result<(ActiveDecoder, String, Option<f64>), YtmError> {
    let stream = rt.block_on(ytm.resolve_stream(&track.video_id, true))?;
    match open_stream_decoder(
        &stream,
        ytm,
        rt,
        codecs,
        device_rate,
        device_channels,
        Arc::clone(&cancel),
    ) {
        Ok(res) => Ok(res),
        Err(err) => {
            // If googlevideo refused mid-stream (403) on a non-HLS file, renew/flip to HLS once.
            if !stream.is_hls {
                rt.block_on(ytm.file_refused());
                if let Ok(retry_stream) = rt.block_on(ytm.resolve_stream(&track.video_id, true)) {
                    if let Ok(res) = open_stream_decoder(
                        &retry_stream,
                        ytm,
                        rt,
                        codecs,
                        device_rate,
                        device_channels,
                        cancel,
                    ) {
                        return Ok(res);
                    }
                }
            }
            Err(err)
        }
    }
}

fn open_stream_decoder(
    stream: &ResolvedStream,
    ytm: &Arc<YtmClient>,
    rt: &Handle,
    codecs: &CodecRegistry,
    device_rate: u32,
    device_channels: usize,
    cancel: Arc<AtomicBool>,
) -> Result<(ActiveDecoder, String, Option<f64>), YtmError> {
    let codec_label = stream.codec_label().to_string();
    let (source, hint_ext): (Box<dyn MediaSource>, Option<&str>) = if stream.is_hls {
        let hls_bytes = fetch_hls_audio_bytes(&stream.url, &stream.user_agent, ytm.http(), rt, &cancel)?;
        let ext = if hls_bytes.starts_with(&[0xFF, 0xF1]) || hls_bytes.starts_with(&[0xFF, 0xF9]) {
            Some("aac")
        } else {
            Some("mp4")
        };
        (Box::new(io::Cursor::new(hls_bytes)), ext)
    } else {
        let refused = Arc::new(AtomicBool::new(false));
        let range = HttpRangeSource::new(
            stream.url.clone(),
            stream.user_agent.clone(),
            stream.content_length,
            ytm.http().clone(),
            rt.clone(),
            cancel,
            refused,
        );
        let ext = if stream.mime_type.contains("webm") {
            Some("webm")
        } else {
            Some("mp4")
        };
        (Box::new(range), ext)
    };

    let mut hint = Hint::new();
    if let Some(ext) = hint_ext {
        hint.with_extension(ext);
    }
    let mss = MediaSourceStream::new(source, Default::default());
    let format = symphonia::default::get_probe()
        .probe(
            &hint,
            mss,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .map_err(|e| YtmError::Audio(format!("Unsupported stream container: {e}")))?;

    let audio_track = format
        .default_track(TrackType::Audio)
        .ok_or_else(|| YtmError::Audio("No audio track found in stream".into()))?;
    let track_id = audio_track.id;
    let time_base = audio_track.time_base;
    let container_dur = audio_track
        .duration
        .and_then(|d| time_base.map(|tb| tb.calc_duration_saturating(d).as_secs_f64()));
    let codec_params = audio_track
        .codec_params
        .as_ref()
        .and_then(|p| p.audio())
        .ok_or_else(|| YtmError::Audio("Track missing audio codec parameters".into()))?
        .clone();

    let track_rate = codec_params.sample_rate.unwrap_or(device_rate);
    let track_channels = codec_params
        .channels
        .as_ref()
        .map(|c| c.count())
        .unwrap_or(2)
        .max(1);

    let decoder = codecs
        .make_audio_decoder(&codec_params, &AudioDecoderOptions::default())
        .map_err(|e| YtmError::Audio(format!("Failed to initialize audio decoder: {e}")))?;

    let resampler = if track_rate != device_rate {
        Some(
            Fft::<f32>::new(
                track_rate as usize,
                device_rate as usize,
                1024,
                device_channels,
                FixedSync::Input,
            )
            .map_err(|e| YtmError::Audio(format!("Resampler init failed: {e}")))?,
        )
    } else {
        None
    };

    let dur = stream.duration.or(container_dur);
    Ok((
        ActiveDecoder {
            format,
            decoder,
            track_id,
            track_channels,
            time_base,
            duration_secs: dur,
            resampler,
            resample_pending: Vec::new(),
            eof: false,
            tracking: stream.tracking.clone(),
            playback_reported: false,
            ytm: Arc::clone(ytm),
            rt: rt.clone(),
        },
        codec_label,
        dur,
    ))
}

fn fetch_hls_audio_bytes(
    manifest_url: &str,
    ua: &str,
    http: &Client,
    rt: &Handle,
    cancel: &AtomicBool,
) -> Result<Vec<u8>, YtmError> {
    let mut current_url = manifest_url.to_string();
    let media = loop {
        if cancel.load(Ordering::Relaxed) {
            return Err(YtmError::Audio("Cancelled".into()));
        }
        let text = rt
            .block_on(async {
                http.get(&current_url)
                    .header("User-Agent", ua)
                    .send()
                    .await?
                    .error_for_status()?
                    .text()
                    .await
            })
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        match parse_m3u8(&current_url, &text) {
            Some(M3u8Playlist::Master { audio_uri }) => current_url = audio_uri,
            Some(M3u8Playlist::Media { init_uri, segments }) => break (init_uri, segments),
            None => return Err(YtmError::BadResponse("unreadable HLS playlist".into())),
        }
    };

    let (init_uri, segments) = media;
    let mut combined = Vec::new();
    if let Some(init) = init_uri {
        let bytes = fetch_bytes(&init, ua, http, rt)?;
        combined.extend_from_slice(&bytes);
    }
    let is_fmp4 = !combined.is_empty();
    // Cap initial HLS prefetch to first ~20 segments if very long, or all segments for a song.
    for seg in segments.into_iter().take(60) {
        if cancel.load(Ordering::Relaxed) {
            return Err(YtmError::Audio("Cancelled".into()));
        }
        let bytes = fetch_bytes(&seg, ua, http, rt)?;
        if !is_fmp4 && bytes.first() == Some(&0x47) {
            combined.extend_from_slice(&extract_ts_audio(&bytes));
        } else {
            combined.extend_from_slice(&bytes);
        }
    }
    if combined.is_empty() {
        return Err(YtmError::NoAudioStream);
    }
    Ok(combined)
}

fn fetch_bytes(url: &str, ua: &str, http: &Client, rt: &Handle) -> Result<Vec<u8>, YtmError> {
    rt.block_on(async {
        let resp = http
            .get(url)
            .header("User-Agent", ua)
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        if !resp.status().is_success() {
            return Err(YtmError::Http {
                status: resp.status().as_u16(),
                message: String::new(),
            });
        }
        resp.bytes()
            .await
            .map(|b| b.to_vec())
            .map_err(|e| YtmError::Transport(e.to_string()))
    })
}

pub fn map_channels(samples: &[f32], src_ch: usize, dst_ch: usize) -> Vec<f32> {
    if src_ch == dst_ch {
        return samples.to_vec();
    }
    let frames = samples.len() / src_ch.max(1);
    let mut out = Vec::with_capacity(frames * dst_ch);
    for frame in samples.chunks_exact(src_ch) {
        if src_ch == 1 {
            for _ in 0..dst_ch {
                out.push(frame[0]);
            }
        } else {
            for ch in 0..dst_ch {
                out.push(frame[ch.min(src_ch - 1)]);
            }
        }
    }
    out
}

pub fn resample_chunk(
    resampler: &mut Fft<f32>,
    pending: &mut Vec<f32>,
    input_interleaved: &[f32],
    channels: usize,
) -> Vec<f32> {
    pending.extend_from_slice(input_interleaved);
    let mut out = Vec::new();
    let chunk_frames = resampler.input_frames_next();
    let needed_samples = chunk_frames * channels;
    let mut out_buf = vec![0.0f32; resampler.output_frames_max() * channels];
    let out_cap = out_buf.len() / channels;
    let indexing = Indexing::new();

    while pending.len() >= needed_samples {
        let in_adapter = InterleavedSlice::new(&pending[..needed_samples], channels, chunk_frames)
            .expect("valid input slice");
        let mut out_adapter =
            InterleavedSlice::new_mut(&mut out_buf, channels, out_cap).expect("valid output slice");
        let (_, written) = resampler
            .process_into_buffer(&in_adapter, &mut out_adapter, Some(&indexing))
            .expect("resampler process");
        out.extend_from_slice(&out_buf[..written * channels]);
        pending.drain(..needed_samples);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    #[test]
    fn decodes_opus_sine_webm_fixture_with_symphonia_opus() {
        let mut path = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        path.push("../../reference/Tests/YTMKitTests/Fixtures/opus_sine.webm");
        let data = std::fs::read(&path).expect("read opus_sine.webm");

        let codecs = build_codec_registry();
        let mut hint = Hint::new();
        hint.with_extension("webm");
        let mss = MediaSourceStream::new(Box::new(io::Cursor::new(data)), Default::default());
        let mut format = symphonia::default::get_probe()
            .probe(
                &hint,
                mss,
                FormatOptions::default(),
                MetadataOptions::default(),
            )
            .expect("probe webm");

        let track = format.default_track(TrackType::Audio).expect("audio track");
        let track_id = track.id;
        let params = track
            .codec_params
            .as_ref()
            .and_then(|p| p.audio())
            .expect("audio codec params")
            .clone();
        assert_eq!(params.sample_rate, Some(48_000));

        let mut decoder = codecs
            .make_audio_decoder(&params, &AudioDecoderOptions::default())
            .expect("opus decoder");

        let mut total_frames = 0usize;
        while let Some(packet) = format.next_packet().expect("next packet") {
            if packet.track_id != track_id {
                continue;
            }
            let buf = decoder.decode(&packet).expect("decode opus packet");
            total_frames += buf.frames();
        }
        // opus_sine.webm contains 101 packets * 960 frames = 96,960 frames (Opus pre-skip may trim first frame's 312 samples or include them depending on container/decoder).
        assert!(total_frames >= 96_000 && total_frames <= 101 * 960);
    }

    #[test]
    fn parses_master_and_media_m3u8() {
        let master = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",URI=\"audio.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=128000\nvideo.m3u8\n";
        assert_eq!(
            parse_m3u8("https://example.com/hls/master.m3u8", master),
            Some(M3u8Playlist::Master {
                audio_uri: "https://example.com/hls/audio.m3u8".into()
            })
        );

        let media = "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:5.0,\n0.m4s\n#EXTINF:5.0,\n1.m4s\n";
        assert_eq!(
            parse_m3u8("https://example.com/hls/audio.m3u8", media),
            Some(M3u8Playlist::Media {
                init_uri: Some("https://example.com/hls/init.mp4".into()),
                segments: vec![
                    "https://example.com/hls/0.m4s".into(),
                    "https://example.com/hls/1.m4s".into()
                ]
            })
        );
    }

    #[test]
    fn extracts_audio_from_mpeg_ts_packet() {
        let mut pkt = [0u8; 188];
        pkt[0] = 0x47;
        pkt[1] = 0x41; // PUSI=1, PID high=1
        pkt[2] = 0x00; // PID=0x100
        pkt[3] = 0x10; // payload only
        // PES header: 00 00 01 C0 00 00 80 00 00 + ADTS bytes
        pkt[4..13].copy_from_slice(&[0x00, 0x00, 0x01, 0xC0, 0x00, 0x00, 0x80, 0x00, 0x00]);
        pkt[13] = 0xFF;
        pkt[14] = 0xF1;
        let out = extract_ts_audio(&pkt);
        assert_eq!(&out[..2], &[0xFF, 0xF1]);
    }

    #[test]
    fn resamples_44100_to_48000() {
        let mut resampler =
            Fft::<f32>::new(44100, 48000, 1024, 2, FixedSync::Input).expect("resampler");
        let mut pending = Vec::new();
        let input = vec![0.25f32; 4096 * 2];
        let out = resample_chunk(&mut resampler, &mut pending, &input, 2);
        assert!(!out.is_empty());
    }
}
