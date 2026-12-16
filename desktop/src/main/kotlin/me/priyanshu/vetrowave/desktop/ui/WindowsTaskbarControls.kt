package me.priyanshu.vetrowave.desktop.ui

import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinDef.HICON
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinGDI
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.platform.win32.WinUser.WindowProc
import com.sun.jna.ptr.PointerByReference
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.Window
import java.awt.geom.GeneralPath
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities

/**
 * Registers Windows 10/11 Taskbar Thumbnail Toolbar buttons
 * (`Like ♥`, `[spacer]`, `Previous`, `Play/Pause`, `Next`) on the Compose Desktop `Window`
 * via COM `ITaskbarList3`.
 */
class WindowsTaskbarControls(
    private val awtWindow: Window,
    private val onToggleLike: () -> Unit,
    private val onPrevious: () -> Unit,
    private val onPlayPause: () -> Unit,
    private val onNext: () -> Unit,
) {
    companion object {
        private const val WM_COMMAND = 0x0111
        private const val ID_LIKE = 1000
        private const val ID_SPACER_LEFT = 1009
        private const val ID_PREV = 1001
        private const val ID_PLAY_PAUSE = 1002
        private const val ID_NEXT = 1003
        private const val ID_SPACER_RIGHT_1 = 1010
        private const val ID_SPACER_RIGHT_2 = 1011

        private const val THBF_ENABLED = 0x00000000
        private const val THBF_DISABLED = 0x00000001
        private const val THBF_NOBACKGROUND = 0x00000004
        private const val THBF_NONINTERACTIVE = 0x00000010

        private const val THB_ICON = 0x00000002
        private const val THB_TOOLTIP = 0x00000004
        private const val THB_FLAGS = 0x00000008

        private const val CBM_INIT = 0x04
        private val CLSID_TASKBAR_LIST = Guid.GUID.fromString("{56FDF344-FD6D-11d0-958A-006097C9A090}")
        private val IID_ITASKBAR_LIST3 = Guid.GUID.fromString("{EA1AFB91-9E28-4B86-90E9-9E9F8A5EEFAF}")
        private const val CLSCTX_INPROC_SERVER = 0x1
        // 7 slots puts Heart at leftmost corner and Prev / Play / Next dead-center with transparent spacers
        private const val BUTTON_COUNT = 7
    }

    @Structure.FieldOrder("dwMask", "iId", "iBitmap", "hIcon", "szTip", "dwFlags")
    open class THUMBBUTTON : Structure() {
        @JvmField var dwMask: Int = 0
        @JvmField var iId: Int = 0
        @JvmField var iBitmap: Int = 0
        @JvmField var hIcon: HICON? = null
        @JvmField var szTip: CharArray = CharArray(260)
        @JvmField var dwFlags: Int = 0

        fun setTip(tip: String) {
            szTip.fill('\u0000')
            val chars = tip.take(259).toCharArray()
            chars.copyInto(szTip)
        }
    }

    private interface User32Ext : com.sun.jna.win32.StdCallLibrary {
        fun SetWindowLongPtrW(
            hWnd: HWND,
            nIndex: Int,
            dwNewLong: WindowProc,
        ): Pointer?

        fun CreateIconIndirect(piconinfo: WinGDI.ICONINFO): HICON?

        companion object {
            val INSTANCE: User32Ext = Native.load(
                "user32",
                User32Ext::class.java,
                com.sun.jna.win32.W32APIOptions.DEFAULT_OPTIONS,
            )
        }
    }

    private interface Gdi32Ext : com.sun.jna.win32.StdCallLibrary {
        fun CreateBitmap(
            nWidth: Int,
            nHeight: Int,
            nPlanes: Int,
            nBitCount: Int,
            lpBits: Pointer?,
        ): WinDef.HBITMAP?

        companion object {
            val INSTANCE: Gdi32Ext = Native.load(
                "gdi32",
                Gdi32Ext::class.java,
                com.sun.jna.win32.W32APIOptions.DEFAULT_OPTIONS,
            )
        }
    }

    private var installed = false
    private var disposed = false
    private var hwnd: HWND? = null
    private var taskbarPtr: Pointer? = null
    private var prevWndProc: Pointer? = null
    private var wndProcCallback: WindowProc? = null
    private var taskbarCreatedMsg: Int = 0

    private var iconHeartOutline: HICON? = null
    private var iconHeartFilled: HICON? = null
    private var iconEmpty: HICON? = null
    private var iconPrev: HICON? = null
    private var iconPlay: HICON? = null
    private var iconPause: HICON? = null
    private var iconNext: HICON? = null

    private var buttonsAdded = false
    private var currentPlaying = false
    private var currentLiked = false
    private var currentHasSong = false

    fun install() {
        if (installed) return
        installed = true
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return

        SwingUtilities.invokeLater {
            if (disposed || !awtWindow.isDisplayable) return@invokeLater
            runCatching {
                val ptr = Native.getWindowPointer(awtWindow)
                val winHwnd = HWND(ptr)
                hwnd = winHwnd

                Ole32.INSTANCE.CoInitializeEx(Pointer.NULL, Ole32.COINIT_APARTMENTTHREADED)
                taskbarCreatedMsg = User32.INSTANCE.RegisterWindowMessage("TaskbarButtonCreated")

                iconHeartOutline = createIcon(GlyphKind.HEART_OUTLINE)
                iconHeartFilled = createIcon(GlyphKind.HEART_FILLED)
                iconEmpty = createIcon(GlyphKind.EMPTY)
                iconPrev = createIcon(GlyphKind.PREVIOUS)
                iconPlay = createIcon(GlyphKind.PLAY)
                iconPause = createIcon(GlyphKind.PAUSE)
                iconNext = createIcon(GlyphKind.NEXT)

                val proc = WindowProc { h, uMsg, wParam, lParam ->
                    if (taskbarCreatedMsg != 0 && uMsg == taskbarCreatedMsg) {
                        buttonsAdded = false
                        ensureTaskbarAndAddButtons()
                    } else if (uMsg == WM_COMMAND) {
                        val cmdId = wParam.toInt() and 0xFFFF
                        when (cmdId) {
                            ID_LIKE -> onToggleLike()
                            ID_PREV -> onPrevious()
                            ID_PLAY_PAUSE -> onPlayPause()
                            ID_NEXT -> onNext()
                        }
                    }
                    val prev = prevWndProc
                    if (prev != null) {
                        User32.INSTANCE.CallWindowProc(prev, h, uMsg, wParam, lParam)
                    } else {
                        User32.INSTANCE.DefWindowProc(h, uMsg, wParam, lParam)
                    }
                }
                wndProcCallback = proc
                prevWndProc = User32Ext.INSTANCE.SetWindowLongPtrW(winHwnd, WinUser.GWL_WNDPROC, proc)

                ensureTaskbarAndAddButtons()
            }
        }
    }

    fun updateState(isPlaying: Boolean, isLiked: Boolean, hasSong: Boolean) {
        currentPlaying = isPlaying
        currentLiked = isLiked
        currentHasSong = hasSong
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return
        SwingUtilities.invokeLater {
            if (disposed) return@invokeLater
            runCatching {
                if (!buttonsAdded) {
                    ensureTaskbarAndAddButtons()
                } else {
                    updateButtons()
                }
            }
        }
    }

    fun dispose() {
        disposed = true
        SwingUtilities.invokeLater {
            runCatching {
                val h = hwnd
                val prev = prevWndProc
                if (h != null && prev != null) {
                    User32.INSTANCE.SetWindowLongPtr(h, WinUser.GWL_WNDPROC, prev)
                }
                prevWndProc = null
                wndProcCallback = null
                taskbarPtr?.let { invokeComMethod(it, 2, arrayOf(it)) } // IUnknown::Release
                taskbarPtr = null
                listOfNotNull(
                    iconHeartOutline,
                    iconHeartFilled,
                    iconEmpty,
                    iconPrev,
                    iconPlay,
                    iconPause,
                    iconNext,
                ).forEach {
                    runCatching { User32.INSTANCE.DestroyIcon(it) }
                }
            }
        }
    }

    private fun ensureTaskbarAndAddButtons() {
        val h = hwnd ?: return
        if (taskbarPtr == null) {
            val ref = PointerByReference()
            val hr = Ole32.INSTANCE.CoCreateInstance(
                CLSID_TASKBAR_LIST,
                null,
                CLSCTX_INPROC_SERVER,
                IID_ITASKBAR_LIST3,
                ref,
            )
            if (hr.toInt() != 0) return
            val ptr = ref.value ?: return
            taskbarPtr = ptr
            // ITaskbarList::HrInit is vtable index 3
            val hrInit = invokeComMethod(ptr, 3, arrayOf(ptr))
            if (hrInit != 0) return
        }
        val ptr = taskbarPtr ?: return
        if (!buttonsAdded) {
            val buttons = buildButtonsArray()
            // ITaskbarList3::ThumbBarAddButtons is vtable index 15
            val res = invokeComMethod(ptr, 15, arrayOf(ptr, h, BUTTON_COUNT, buttons[0].pointer))
            if (res == 0) buttonsAdded = true
        } else {
            updateButtons()
        }
    }

    private fun updateButtons() {
        val h = hwnd ?: return
        val ptr = taskbarPtr ?: return
        val buttons = buildButtonsArray()
        // ITaskbarList3::ThumbBarUpdateButtons is vtable index 16
        invokeComMethod(ptr, 16, arrayOf(ptr, h, BUTTON_COUNT, buttons[0].pointer))
    }

    private fun buildButtonsArray(): Array<THUMBBUTTON> {
        val proto = THUMBBUTTON()
        @Suppress("UNCHECKED_CAST")
        val buttons = proto.toArray(BUTTON_COUNT) as Array<THUMBBUTTON>
        val mask = THB_ICON or THB_TOOLTIP or THB_FLAGS
        val transportFlags = if (currentHasSong) THBF_ENABLED else THBF_DISABLED

        buttons[0].dwMask = mask
        buttons[0].iId = ID_LIKE
        buttons[0].hIcon = if (currentLiked) iconHeartFilled else iconHeartOutline
        buttons[0].setTip(if (currentLiked) "Remove from Liked Songs" else "Like Song")
        buttons[0].dwFlags = if (currentHasSong) THBF_ENABLED else THBF_DISABLED

        fun configureSpacer(btn: THUMBBUTTON, id: Int) {
            btn.dwMask = THB_ICON or THB_FLAGS
            btn.iId = id
            btn.hIcon = iconEmpty
            btn.setTip("")
            btn.dwFlags = THBF_DISABLED or THBF_NOBACKGROUND or THBF_NONINTERACTIVE
        }

        // Invisible left spacer so Heart sits at the leftmost corner while transport stays centered
        configureSpacer(buttons[1], ID_SPACER_LEFT)

        buttons[2].dwMask = mask
        buttons[2].iId = ID_PREV
        buttons[2].hIcon = iconPrev
        buttons[2].setTip("Previous")
        buttons[2].dwFlags = transportFlags

        buttons[3].dwMask = mask
        buttons[3].iId = ID_PLAY_PAUSE
        buttons[3].hIcon = if (currentPlaying) iconPause else iconPlay
        buttons[3].setTip(if (currentPlaying) "Pause" else "Play")
        buttons[3].dwFlags = transportFlags

        buttons[4].dwMask = mask
        buttons[4].iId = ID_NEXT
        buttons[4].hIcon = iconNext
        buttons[4].setTip("Next")
        buttons[4].dwFlags = transportFlags

        // Invisible right spacers balancing slots 0..1 on the left so transport stays centered
        configureSpacer(buttons[5], ID_SPACER_RIGHT_1)
        configureSpacer(buttons[6], ID_SPACER_RIGHT_2)

        buttons.forEach { it.write() }
        return buttons
    }

    private fun invokeComMethod(comObj: Pointer, vtableIndex: Int, args: Array<Any>): Int {
        val vtable = comObj.getPointer(0)
        val fnPtr = vtable.getPointer(vtableIndex.toLong() * Native.POINTER_SIZE)
        val fn = Function.getFunction(fnPtr, Function.ALT_CONVENTION)
        return fn.invokeInt(args)
    }

    private enum class GlyphKind { HEART_OUTLINE, HEART_FILLED, EMPTY, PREVIOUS, PLAY, PAUSE, NEXT }

    private fun createHeartPath(): GeneralPath {
        val p = GeneralPath()
        p.moveTo(10.0, 16.5)
        p.curveTo(5.0, 13.0, 2.8, 10.1, 2.8, 7.0)
        p.curveTo(2.8, 4.7, 4.6, 3.2, 6.7, 3.2)
        p.curveTo(8.1, 3.2, 9.3, 4.0, 10.0, 5.2)
        p.curveTo(10.7, 4.0, 11.9, 3.2, 13.3, 3.2)
        p.curveTo(15.4, 3.2, 17.2, 4.7, 17.2, 7.0)
        p.curveTo(17.2, 10.1, 15.0, 13.0, 10.0, 16.5)
        p.closePath()
        return p
    }

    private fun createIcon(kind: GlyphKind): HICON? {
        val size = 20
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.stroke = BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        when (kind) {
            GlyphKind.EMPTY -> Unit
            GlyphKind.HEART_OUTLINE -> {
                g.draw(createHeartPath())
            }
            GlyphKind.HEART_FILLED -> {
                g.color = Color(0xFF, 0x3B, 0x5C, 0xFF)
                g.fill(createHeartPath())
            }
            GlyphKind.PREVIOUS -> {
                fun triLeft(tipX: Float, baseX: Float) {
                    val tp = GeneralPath()
                    tp.moveTo(tipX.toDouble(), 10.0)
                    tp.lineTo(baseX.toDouble(), 5.0)
                    tp.lineTo(baseX.toDouble(), 15.0)
                    tp.closePath()
                    g.fill(tp)
                }
                triLeft(2.5f, 9.5f)
                triLeft(9.5f, 16.5f)
            }
            GlyphKind.PLAY -> {
                val tp = GeneralPath()
                tp.moveTo(6.0, 4.0)
                tp.lineTo(16.0, 10.0)
                tp.lineTo(6.0, 16.0)
                tp.closePath()
                g.fill(tp)
            }
            GlyphKind.PAUSE -> {
                g.fillRoundRect(5, 4, 3, 12, 2, 2)
                g.fillRoundRect(12, 4, 3, 12, 2, 2)
            }
            GlyphKind.NEXT -> {
                fun triRight(baseX: Float, tipX: Float) {
                    val tp = GeneralPath()
                    tp.moveTo(baseX.toDouble(), 5.0)
                    tp.lineTo(tipX.toDouble(), 10.0)
                    tp.lineTo(baseX.toDouble(), 15.0)
                    tp.closePath()
                    g.fill(tp)
                }
                triRight(3.5f, 10.5f)
                triRight(10.5f, 17.5f)
            }
        }
        g.dispose()

        val pixels = IntArray(size * size)
        img.getRGB(0, 0, size, size, pixels, 0, size)
        val bmp = com.sun.jna.Memory((size * size * 4).toLong())
        for (i in pixels.indices) {
            bmp.setInt((i * 4).toLong(), pixels[i])
        }
        val bi = WinGDI.BITMAPINFO()
        bi.bmiHeader.biSize = bi.bmiHeader.size()
        bi.bmiHeader.biWidth = size
        bi.bmiHeader.biHeight = -size // top-down
        bi.bmiHeader.biPlanes = 1
        bi.bmiHeader.biBitCount = 32
        bi.bmiHeader.biCompression = WinGDI.BI_RGB

        val hdc = User32.INSTANCE.GetDC(null)
        val memHbitmap = com.sun.jna.platform.win32.GDI32.INSTANCE.CreateDIBitmap(
            hdc,
            bi.bmiHeader,
            CBM_INIT,
            bmp,
            bi,
            WinGDI.DIB_RGB_COLORS,
        )
        User32.INSTANCE.ReleaseDC(null, hdc)
        val maskStride = ((size + 15) / 16) * 2
        val maskBytes = ByteArray(maskStride * size) { 0xFF.toByte() }
        val maskMem = com.sun.jna.Memory(maskBytes.size.toLong())
        maskMem.write(0, maskBytes, 0, maskBytes.size)
        val maskHbitmap = Gdi32Ext.INSTANCE.CreateBitmap(size, size, 1, 1, maskMem)

        val ii = WinGDI.ICONINFO()
        ii.fIcon = true
        ii.xHotspot = 0
        ii.yHotspot = 0
        ii.hbmMask = maskHbitmap
        ii.hbmColor = memHbitmap
        val hicon = User32Ext.INSTANCE.CreateIconIndirect(ii)
        com.sun.jna.platform.win32.GDI32.INSTANCE.DeleteObject(memHbitmap)
        com.sun.jna.platform.win32.GDI32.INSTANCE.DeleteObject(maskHbitmap)
        return hicon
    }
}

/**
 * Borderless fullscreen helper for Windows Compose Desktop windows.
 * Avoids AWT `GraphicsDevice.setFullScreenWindow` (which enters Direct3D Exclusive Fullscreen
 * on Windows and can freeze Skiko hit-testing or get stuck on exit) and restores cleanly to Maximized.
 */
object WindowsFullscreenHelper {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val WS_MAXIMIZE_FLAG = 0x01000000
    private var savedStyle: Int? = null
    private var savedRect: WinDef.RECT? = null

    private interface DwmApiExt : com.sun.jna.win32.StdCallLibrary {
        fun DwmSetWindowAttribute(
            hwnd: HWND,
            dwAttribute: Int,
            pvAttribute: com.sun.jna.ptr.IntByReference,
            cbAttribute: Int,
        ): Int

        companion object {
            val INSTANCE: DwmApiExt? = runCatching {
                Native.load("dwmapi", DwmApiExt::class.java)
            }.getOrNull()
        }
    }

    fun setImmersiveDarkTitleBar(awtWindow: Window, dark: Boolean) {
        val osName = System.getProperty("os.name").orEmpty()
        if (!osName.contains("Windows", ignoreCase = true)) return
        runCatching {
            val ptr = Native.getWindowPointer(awtWindow) ?: return
            val hwnd = HWND(ptr)
            val valRef = com.sun.jna.ptr.IntByReference(if (dark) 1 else 0)
            DwmApiExt.INSTANCE?.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, valRef, 4)
        }
    }

    fun setBorderlessFullscreen(awtWindow: Window, enable: Boolean): Boolean {
        val osName = System.getProperty("os.name").orEmpty()
        if (!osName.contains("Windows", ignoreCase = true)) return false
        return runCatching {
            val ptr = Native.getWindowPointer(awtWindow) ?: return false
            val hwnd = HWND(ptr)
            val user32 = User32.INSTANCE
            val chromeMask = WinUser.WS_CAPTION or
                WinUser.WS_THICKFRAME or
                WinUser.WS_MINIMIZEBOX or
                WinUser.WS_MAXIMIZEBOX or
                WinUser.WS_SYSMENU or
                WS_MAXIMIZE_FLAG

            if (enable) {
                val curStyle = user32.GetWindowLong(hwnd, WinUser.GWL_STYLE)
                if (savedStyle == null) {
                    savedStyle = curStyle
                }
                if (savedRect == null) {
                    val r = WinDef.RECT()
                    if (user32.GetWindowRect(hwnd, r)) {
                        savedRect = r
                    }
                }
                val hMon = user32.MonitorFromWindow(hwnd, WinUser.MONITOR_DEFAULTTONEAREST)
                val info = WinUser.MONITORINFO()
                info.cbSize = info.size()
                user32.GetMonitorInfo(hMon, info)
                val mr = info.rcMonitor
                val newStyle = (savedStyle ?: curStyle) and chromeMask.inv()
                user32.SetWindowLong(hwnd, WinUser.GWL_STYLE, newStyle)
                user32.SetWindowPos(
                    hwnd,
                    WinDef.HWND(Pointer.createConstant(-1L)), // HWND_TOPMOST briefly covers taskbar cleanly
                    mr.left,
                    mr.top,
                    mr.right - mr.left,
                    mr.bottom - mr.top,
                    WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED or WinUser.SWP_SHOWWINDOW,
                )
                // Drop TOPMOST immediately while keeping window active & focusable for Esc and button clicks
                user32.SetWindowPos(
                    hwnd,
                    WinDef.HWND(Pointer.createConstant(-2L)), // HWND_NOTOPMOST
                    mr.left,
                    mr.top,
                    mr.right - mr.left,
                    mr.bottom - mr.top,
                    WinUser.SWP_NOOWNERZORDER or WinUser.SWP_SHOWWINDOW,
                )
                user32.SetForegroundWindow(hwnd)
                SwingUtilities.invokeLater {
                    awtWindow.toFront()
                    awtWindow.requestFocus()
                    awtWindow.requestFocusInWindow()
                    (awtWindow as? javax.swing.JFrame)?.rootPane?.requestFocusInWindow()
                }
            } else {
                val restoreStyle = savedStyle ?: (user32.GetWindowLong(hwnd, WinUser.GWL_STYLE) or WinUser.WS_OVERLAPPEDWINDOW)
                user32.SetWindowLong(hwnd, WinUser.GWL_STYLE, restoreStyle)
                val sr = savedRect
                if (sr != null) {
                    user32.SetWindowPos(
                        hwnd,
                        null,
                        sr.left,
                        sr.top,
                        (sr.right - sr.left).coerceAtLeast(960),
                        (sr.bottom - sr.top).coerceAtLeast(640),
                        WinUser.SWP_NOZORDER or WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED or WinUser.SWP_SHOWWINDOW,
                    )
                } else {
                    user32.SetWindowPos(
                        hwnd,
                        null,
                        0,
                        0,
                        0,
                        0,
                        WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED or WinUser.SWP_SHOWWINDOW,
                    )
                }
                savedStyle = null
                savedRect = null
                user32.ShowWindow(hwnd, WinUser.SW_MAXIMIZE)
                user32.SetForegroundWindow(hwnd)
                SwingUtilities.invokeLater {
                    (awtWindow as? java.awt.Frame)?.extendedState = java.awt.Frame.MAXIMIZED_BOTH
                    awtWindow.toFront()
                    awtWindow.requestFocus()
                    awtWindow.requestFocusInWindow()
                }
            }
            true
        }.getOrDefault(false)
    }
}
