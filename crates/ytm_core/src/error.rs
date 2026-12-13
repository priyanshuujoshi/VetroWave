use thiserror::Error;

/// Errors returned by the InnerTube protocol, stream resolver, or audio engine.
#[derive(Debug, Error, Clone, PartialEq, Eq)]
pub enum YtmError {
    #[error("YouTube Music answered HTTP {status}{}", if message.is_empty() { ".".to_string() } else { format!(": {message}") })]
    Http { status: u16, message: String },

    #[error("YouTube Music sent an answer ytms can't read ({0}).")]
    BadResponse(String),

    #[error("YouTube wants you to sign in to play this: {0}")]
    LoginRequired(String),

    #[error("This song is age-restricted. Age-restricted songs need a signed-in Premium account, and ytms doesn't support that yet.")]
    AgeRestricted(String),

    #[error("This song is for YouTube Music Premium members only.")]
    PremiumOnly(String),

    #[error("This song can't be played: {0}")]
    Unplayable(String),

    #[error("YouTube Music doesn't have this any more.")]
    Gone(String),

    #[error("YouTube didn't offer a playable audio stream for this song.")]
    NoAudioStream,

    #[error("You're signed out of YouTube. Sign in again.")]
    SignedOut,

    #[error("Network or transport error: {0}")]
    Transport(String),

    #[error("Audio playback error: {0}")]
    Audio(String),
}
