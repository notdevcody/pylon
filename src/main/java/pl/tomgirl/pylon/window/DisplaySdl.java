package pl.tomgirl.pylon.window;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.Drawable;
import pl.tomgirl.pylon.Platform;
import pl.tomgirl.pylon.Pylon;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.LWJGLException;
import org.lwjgl.PointerBuffer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.sdl.*;
import org.lwjgl.system.Callback;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.sdl.SDLError.SDL_GetError;
import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.sdl.SDLRect.SDL_PointInRect;
import static org.lwjgl.sdl.SDLStdinc.SDL_SetMemoryFunctions;
import static org.lwjgl.sdl.SDLStdinc.nSDL_GetMemoryFunctions;
import static org.lwjgl.sdl.SDLVideo.*;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.memAddress;

@SuppressWarnings("unused")
public class DisplaySdl {
    private static final DisplaySdl INSTANCE = new DisplaySdl();

    private boolean videoInitialized;
    private SDL_Event event;
    private SDL_WindowEvent windowEvent;
    private final Drawable drawable = new SurfaceDrawable();
    private final Map<String, String> hints = new HashMap<>();

    private long handle = -1L;
    private GpuSurface surface;
    private String title = "";
    private ByteBuffer[] cachedIcons;

    private int width = 640;
    private int height = 480;
    private int framebufferWidth = 640;
    private int framebufferHeight = 480;
    private int windowedWidth;
    private int windowedHeight;
    private boolean windowedSizeKnown;
    private int windowedX;
    private int windowedY;
    private boolean windowedMaximized;
    private int floatingWidth;
    private int floatingHeight;
    private boolean restoreWindowedPosition;
    private boolean locationSet;

    private boolean resizable;
    private boolean windowResized = true;
    private boolean resizePending;
    private boolean resizeChecked;
    private boolean minimized;
    private boolean fullscreen;
    private boolean fullscreenDeferred;
    private boolean borderless;
    private boolean refitBorderless;
    private boolean borderlessMoved;
    private int borderlessRefits;
    private int paddingRight;
    private int paddingTop;
    private boolean focused;
    private boolean closeRequested;

    private boolean textInputRequested = true;
    private boolean textInputActive;
    private boolean textInputDeferrable;
    private long textInputRequestNanos;
    private int textInputX = -1;
    private int textInputY;
    private int textInputWidth;
    private int textInputHeight;
    private int textInputCursor;

    public static DisplaySdl instance() {
        return INSTANCE;
    }

    public void setSurface(@NotNull GpuSurface surface) {
        if (isCreated()) {
            throw new IllegalStateException("Cannot replace the surface after display creation");
        }
        this.surface = surface;
    }

    public long getHandle() {
        return handle;
    }

    public boolean isCloseRequested() {
        return closeRequested;
    }

    SDL_Event getEvent() {
        if (event == null) {
            event = SDL_Event.calloc();
            windowEvent = event.window();
        }

        return event;
    }

    public Drawable getDrawable() {
        return drawable;
    }

    public void setTextInputActive(boolean active) {
        if (handle > 0 && textInputActive) {
            MainThread.run(() -> check(SDLKeyboard.SDL_ClearComposition(handle)));
        }
        textInputX = -1;
        if (active && !textInputRequested) {
            textInputRequestNanos = System.nanoTime();
        }
        textInputRequested = active;
        updateTextInputState();
    }

    public void setTextInputArea(int x, int y, int width, int height, int cursor, int guiWidth, int guiHeight) {
        if (handle <= 0 || guiWidth <= 0 || guiHeight <= 0) {
            return;
        }

        int areaX = Math.round((float) x * this.width / guiWidth);
        int areaY = Math.round((float) y * this.height / guiHeight);
        int areaWidth = Math.max(1, Math.round((float) width * this.width / guiWidth));
        int areaHeight = Math.max(1, Math.round((float) height * this.height / guiHeight));
        int areaCursor = Math.round((float) cursor * this.width / guiWidth);
        if (areaX == textInputX && areaY == textInputY && areaWidth == textInputWidth
            && areaHeight == textInputHeight && areaCursor == textInputCursor
        ) {
            return;
        }
        MainThread.run(() -> {
            try (MemoryStack stack = stackPush()) {
                SDL_Rect.Buffer area = SDL_Rect.calloc(1, stack)
                    .x(areaX).y(areaY).w(areaWidth).h(areaHeight);
                check(SDLKeyboard.SDL_SetTextInputArea(handle, area, areaCursor));
            }
        });
        textInputX = areaX;
        textInputY = areaY;
        textInputWidth = areaWidth;
        textInputHeight = areaHeight;
        textInputCursor = areaCursor;
    }

    private void updateTextInputState() {
        boolean wanted = imeEnabled && textInputRequested;
        if (handle <= 0 || textInputActive == wanted) {
            return;
        }

        if (isTextInputDeferred() && KeyboardSdl.instance().isAnyKeyDown()
            && System.nanoTime() - textInputRequestNanos < 250_000_000L
        ) {
            return;
        }

        MainThread.run(() -> {
            if (wanted) {
                check(SDLKeyboard.SDL_StartTextInput(handle));
            } else {
                SDLKeyboard.SDL_StopTextInput(handle);
            }
        });
        textInputActive = wanted;
        textInputX = -1;
    }

    boolean isTextInputDeferred() {
        return textInputDeferrable && imeEnabled && textInputRequested && !textInputActive;
    }

    @NotNull
    public String getTitle() {
        return title;
    }

    public void setTitle(@NotNull String title) {
        this.title = title;
        if (isCreated()) {
            MainThread.run(() -> SDL_SetWindowTitle(handle, title));
        }
    }

    @NotNull
    public DisplayMode getDisplayMode() {
        if (!isCreated() && fullscreenDeferred) {
            initializeVideo();
            try (MemoryStack ms = stackPush()) {
                SDL_DisplayMode mode =
                    isExclusiveFullscreen()
                        ? exclusiveDisplayMode(ms)
                        : SDL_GetDesktopDisplayMode(currentDisplay());

                if (mode != null) {
                    float density = highPixelDensity ? mode.pixel_density() : 1f;
                    return new DisplayMode(Math.round(mode.w() * density), Math.round(mode.h() * density), 24, refreshRate(mode));
                }
            }
        }
        return new DisplayMode(framebufferWidth, framebufferHeight, 24, refreshRate(isCreated() ? SDL_GetCurrentDisplayMode(currentDisplay()) : null));
    }

    private static int refreshRate(@Nullable SDL_DisplayMode mode) {
        int refreshRate = mode != null ? Math.round(mode.refresh_rate()) : 0;
        return refreshRate > 0 ? refreshRate : 60;
    }

    public void setDisplayMode(@NotNull DisplayMode mode) {
        width = mode.getWidth();
        height = mode.getHeight();
        if (!fullscreen || !windowedSizeKnown) {
            windowedWidth = width;
            windowedHeight = height;
        }
        float density = isCreated() ? getPixelDensity() : 1f;
        framebufferWidth = Math.round(width * density);
        framebufferHeight = Math.round(height * density);
        windowResized = true;
        resizePending = true;
    }

    public int getX() {
        return getPosition(true);
    }

    public int getY() {
        return getPosition(false);
    }

    private int getPosition(boolean x) {
        if (fullscreen || !isCreated()) {
            return 0;
        }
        return MainThread.call(() -> {
            try (MemoryStack ms = stackPush()) {
                IntBuffer buf = ms.mallocInt(1);
                check(SDL_GetWindowPosition(handle, x ? buf : null, x ? null : buf));
                return buf.get(0);
            }
        });
    }

    public int getWidth() {
        return framebufferWidth;
    }

    public int getHeight() {
        return framebufferHeight;
    }

    public int getWindowWidth() {
        return width;
    }

    public int getWindowHeight() {
        return height;
    }

    public float getPixelDensity() {
        return SDL_GetWindowPixelDensity(handle);
    }

    /// Sets [SDLHints] for window creation.
    public void setWindowHint(String hint, String value) {
        if (isCreated()) {
            throw new IllegalStateException("Window hints cannot be set after Display is created");
        }
        hints.put(hint, value);
    }

    @SuppressWarnings("resource")
    public DisplayMode getDesktopDisplayMode() {
        SDL_DisplayMode mode = SDL_GetDesktopDisplayMode(currentDisplay());
        if (mode == null) {
            DisplayMode best = null;
            for (DisplayMode displayMode : getAvailableDisplayModes()) {
                if (best == null || displayMode.getWidth() * displayMode.getHeight() > best.getWidth() * best.getHeight()) {
                    best = displayMode;
                }
            }
            return best;
        }
        return new DisplayMode(
            mode.w(), mode.h(),
            SDL_PixelFormatDetails.nbits_per_pixel(SDLPixels.nSDL_GetPixelFormatDetails(mode.format())),
            (int) mode.refresh_rate()
        );
    }

    public int setIcon(@NotNull ByteBuffer[] icons) {
        if (!Arrays.equals(cachedIcons, icons)) {
            cachedIcons = Arrays.stream(icons).map(buf -> {
                ByteBuffer copy = ByteBuffer.allocate(buf.remaining());
                copy.put(buf.duplicate());
                copy.flip();
                return copy;
            }).toArray(ByteBuffer[]::new);
        }

        if (!isCreated() || cachedIcons == null || cachedIcons.length == 0) {
            return 0;
        }

        ByteBuffer icon = cachedIcons[0];
        int size = iconSize(icon);
        for (int i = 1; i < cachedIcons.length; i++) {
            int currentSize = iconSize(cachedIcons[i]);
            if (currentSize > size) {
                icon = cachedIcons[i];
                size = currentSize;
            }
        }

        ByteBuffer pixels = MemoryUtil.memAlloc(icon.remaining());
        try {
            pixels.put(icon.duplicate()).flip();
            int iconSize = size;
            MainThread.run(() -> {
                try (SDL_Surface surface = SDLSurface.SDL_CreateSurfaceFrom(
                    iconSize, iconSize, SDLPixels.SDL_PIXELFORMAT_RGBA32, pixels, iconSize * 4
                )) {
                    check(surface != null);
                    check(SDL_SetWindowIcon(handle, surface));
                } catch (Exception e) {
                    Pylon.LOG.log(Level.SEVERE, "Failed to set window icon", e);
                }
            });
        } finally {
            MemoryUtil.memFree(pixels);
        }
        return 1;
    }

    private static int iconSize(ByteBuffer icon) {
        int pixels = icon.remaining() / 4;
        int size = (int) Math.sqrt(pixels);
        if (size == 0 || size * size != pixels || icon.remaining() % 4 != 0) {
            throw new IllegalArgumentException("Icon must be a square RGBA image");
        }
        return size;
    }

    public void update() {
        swapBuffers();
        processMessages();
    }

    public void processMessages() {
        if (!MainThread.DISPATCH && !SDL_IsMainThread()) {
            return;
        }

        windowResized = resizePending || (windowResized && !resizeChecked);
        resizePending = false;
        resizeChecked = false;
        awaitAppKitTracking();
        MainThread.run(this::pollEvents);
        if (borderlessMoved && !minimized) {
            borderlessMoved = false;
            if (borderlessRefits < 3 && MainThread.call(this::borderlessMisplaced)) {
                borderlessRefits++;
                refitBorderless = true;
            }
        }
        if (refitBorderless && !minimized) {
            refitBorderless = false;
            try {
                enterBorderless();
            } catch (Throwable t) {
                Pylon.LOG.log(Level.WARNING, "Failed to refit borderless window: ", t);
            }
        }
        updateTextInputState();
        Keyboard.poll();
        Mouse.poll();
    }

    private static void awaitAppKitTracking() {
        if (Platform.CURRENT != Platform.MACOS || !MainThread.DISPATCH) {
            return;
        }

        while (MainThread.call(AppKitEvents::isTracking)) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void pollEvents() {
        if (Platform.CURRENT == Platform.MACOS) {
            if (MainThread.DISPATCH && AppKitEvents.isTracking()) {
                return;
            }

            AppKitEvents.repost();
        }

        while (SDL_PollEvent(event)) {
            switch (event.type()) {
                case SDL_EVENT_QUIT:
                case SDL_EVENT_WINDOW_CLOSE_REQUESTED:
                    closeRequested = true;
                    break;
                case SDL_EVENT_WINDOW_FOCUS_GAINED:
                    focused = true;
                    borderlessRefits = 0;
                    break;
                case SDL_EVENT_WINDOW_FOCUS_LOST: {
                    focused = false;
                    long nanos = windowEvent.timestamp();
                    if (Keyboard.isCreated()) {
                        KeyboardSdl.instance().releaseAll(nanos);
                    }
                    if (Mouse.isCreated()) {
                        MouseSdl.instance().releaseAll(nanos);
                    }
                    break;
                }
                case SDL_EVENT_WINDOW_SHOWN:
                case SDL_EVENT_WINDOW_RESTORED:
                case SDL_EVENT_WINDOW_MAXIMIZED:
                    minimized = false;
                    break;
                case SDL_EVENT_WINDOW_HIDDEN:
                case SDL_EVENT_WINDOW_MINIMIZED:
                    minimized = true;
                    break;
                case SDL_EVENT_WINDOW_RESIZED:
                    resizeCallback(handle, windowEvent.data1(), windowEvent.data2());
                    borderlessMoved = borderless;
                    break;
                case SDL_EVENT_WINDOW_MOVED:
                    borderlessMoved = borderless;
                    break;
                case SDL_EVENT_WINDOW_PIXEL_SIZE_CHANGED:
                    onFramebufferResize(handle, windowEvent.data1(), windowEvent.data2());
                    break;
                case SDL_EVENT_WINDOW_ENTER_FULLSCREEN:
                    fullscreen = true;
                    windowResized = true;
                    break;
                case SDL_EVENT_WINDOW_LEAVE_FULLSCREEN:
                    fullscreen = borderless;
                    windowResized = true;
                    break;
                case SDL_EVENT_DISPLAY_ADDED:
                case SDL_EVENT_DISPLAY_REMOVED:
                case SDL_EVENT_DISPLAY_MOVED:
                case SDL_EVENT_DISPLAY_CURRENT_MODE_CHANGED:
                case SDL_EVENT_WINDOW_DISPLAY_CHANGED:
                    refitBorderless = borderless;
                    break;
                case SDL_EVENT_KEY_DOWN:
                case SDL_EVENT_KEY_UP:
                case SDL_EVENT_TEXT_INPUT:
                case SDL_EVENT_TEXT_EDITING:
                case SDL_EVENT_TEXT_EDITING_CANDIDATES:
                    if (Keyboard.isCreated()) {
                        KeyboardSdl.instance().processKeyboardEvent(event);
                    }
                    break;
                case SDL_EVENT_MOUSE_BUTTON_DOWN:
                case SDL_EVENT_MOUSE_BUTTON_UP:
                case SDL_EVENT_MOUSE_MOTION:
                case SDL_EVENT_MOUSE_WHEEL:
                case SDL_EVENT_WINDOW_MOUSE_ENTER:
                case SDL_EVENT_WINDOW_MOUSE_LEAVE:
                    if (Mouse.isCreated()) {
                        MouseSdl.instance().processMouseEvent(event);
                    }
                    break;
            }
        }
    }

    private static void check(boolean success) {
        if (!success) {
            throw new IllegalStateException("SDL error encountered: " + SDL_GetError());
        }
    }

    public synchronized void initializeVideo() {
        if (videoInitialized) {
            return;
        }

        MainThread.run(this::initSdlVideo);
        videoInitialized = true;
    }

    private void initSdlVideo() {
        SDL_SetMemoryFunctions(
            MemoryUtil::nmemAllocChecked,
            MemoryUtil::nmemCallocChecked,
            MemoryUtil::nmemReallocChecked,
            MemoryUtil::nmemFree
        );

        check(SDLHints.SDL_SetHint(SDLHints.SDL_HINT_MAC_BACKGROUND_APP, "0"));
        check(SDLHints.SDL_SetHint(SDLHints.SDL_HINT_MOUSE_FOCUS_CLICKTHROUGH, "1"));
        hints.putIfAbsent(SDLHints.SDL_HINT_MOUSE_RELATIVE_SYSTEM_SCALE, rawInput ? "0" : "1");
        hints.putIfAbsent("SDL_BORDERLESS_WINDOWED_STYLE", "0");
        if (Platform.CURRENT == Platform.UNIX && System.getenv("SDL_VIDEO_DRIVER") == null
                && System.getenv("WAYLAND_DISPLAY") != null && new File("/dev/.cros_milestone").exists()) {
            hints.putIfAbsent(SDLHints.SDL_HINT_VIDEO_DRIVER, "wayland,x11");
        }
        hints.forEach((k, v) -> check(SDLHints.SDL_SetHint(k, v)));

        check(SDL_SetAppMetadata("Minecraft", null, "com.mojang.minecraft"));
        check(SDL_SetAppMetadataProperty(SDL_PROP_APP_METADATA_URL_STRING, "https://minecraft.net"));
        check(SDL_SetAppMetadataProperty(SDL_PROP_APP_METADATA_CREATOR_STRING, "Mojang AB"));
        check(SDL_SetAppMetadataProperty(SDL_PROP_APP_METADATA_COPYRIGHT_STRING, "Minecraft EULA: https://minecraft.net/eula"));
        check(SDL_SetAppMetadataProperty(SDL_PROP_APP_METADATA_TYPE_STRING, "game"));

        if (!SDL_Init(SDL_INIT_VIDEO)) {
            throw new IllegalStateException("Unable to initialize SDL: " + SDL_GetError());
        }
        textInputDeferrable = "wayland".equals(SDL_GetCurrentVideoDriver());
    }

    public void create(@NotNull GpuSurface fallbackSurface) throws LWJGLException {
        if (isCreated()) {
            throw new IllegalStateException("Display has already been created");
        }

        initializeVideo();

        GpuSurface surface = this.surface != null ? this.surface : fallbackSurface;
        this.surface = surface;
        windowedWidth = width;
        windowedHeight = height;
        windowedSizeKnown = false;
        fullscreen = false;
        borderless = false;
        restoreWindowedPosition = false;
        locationSet = false;
        refitBorderless = false;
        borderlessMoved = false;
        borderlessRefits = 0;
        paddingRight = 0;
        paddingTop = 0;
        try {
            handle = surface.createWindow(title, width, height, resizable);
        } catch (RuntimeException | Error throwable) {
            surface.destroy();
            this.surface = null;
            handle = -1L;
            throw throwable;
        }

        setFullscreen(fullscreenDeferred);
        if (fullscreenDeferred && !borderless) {
            MainThread.run(this::fitHiddenWindowToDisplay);
        }
        MainThread.run(() -> {
            try (MemoryStack ms = stackPush()) {
                IntBuffer width = ms.mallocInt(1);
                IntBuffer height = ms.mallocInt(1);
                check(SDL_GetWindowSizeInPixels(handle, width, height));
                framebufferWidth = Math.max(1, width.get(0) - pixelPadding(paddingRight));
                framebufferHeight = Math.max(1, height.get(0) - pixelPadding(paddingTop));
            }
        });
        resizePending = true;

        if (cachedIcons != null) {
            setIcon(cachedIcons);
        }

        Mouse.create();
        Keyboard.create();
        MainThread.run(() -> {
            if (Platform.CURRENT == Platform.MACOS) {
                AppKitEvents.install();
            }
            check(SDL_ShowWindow(handle));
            check(SDL_RaiseWindow(handle));
            if (SDL_IsMainThread()) {
                SDL_PumpEvents();
            }
            focused = (SDL_GetWindowFlags(handle) & SDL_WINDOW_INPUT_FOCUS) != 0;
        });
        updateTextInputState();
    }

    private void fitHiddenWindowToDisplay() {
        try (MemoryStack ms = stackPush()) {
            SDL_Rect bounds = SDL_Rect.malloc(ms);
            if (SDL_GetDisplayBounds(currentDisplay(), bounds)
                && SDL_SetWindowPosition(handle, bounds.x(), bounds.y())
                && SDL_SetWindowSize(handle, bounds.w(), bounds.h())
            ) {
                restoreWindowedPosition = true;
            }
        }
    }

    private void onFramebufferResize(long window, int framebufferWidth, int framebufferHeight) {
        if (window != handle) {
            return;
        }

        if (framebufferWidth == 0 || framebufferHeight == 0) {
            minimized = true;
            return;
        }

        minimized = false;
        framebufferWidth -= pixelPadding(paddingRight);
        framebufferHeight -= pixelPadding(paddingTop);
        if (this.framebufferWidth != framebufferWidth || this.framebufferHeight != framebufferHeight) {
            this.framebufferWidth = framebufferWidth;
            this.framebufferHeight = framebufferHeight;
            windowResized = true;
        }
    }

    public boolean isFullscreen() {
        return this.fullscreen;
    }

    public void setFullscreen(boolean fullscreen) {
        if (!isCreated()) {
            fullscreenDeferred = fullscreen;
            return;
        }

        try {
            boolean wasFullscreen = this.fullscreen || MainThread.call(() -> (SDL_GetWindowFlags(handle) & SDL_WINDOW_FULLSCREEN) != 0);
            if (fullscreen) {
                if (currentDisplay() == 0) {
                    Pylon.LOG.log(Level.WARNING, "Failed to find display");
                    return;
                }
                if (!wasFullscreen) {
                    windowedWidth = width;
                    windowedHeight = height;
                    MainThread.run(() -> {
                        try (MemoryStack ms = stackPush()) {
                            IntBuffer x = ms.mallocInt(1);
                            IntBuffer y = ms.mallocInt(1);
                            if (SDL_GetWindowPosition(handle, x, y)) {
                                windowedX = x.get(0);
                                windowedY = y.get(0);
                            }
                            if ((SDL_GetWindowFlags(handle) & SDL_WINDOW_HIDDEN) == 0 && SDL_GetWindowSize(handle, x, y)) {
                                windowedWidth = x.get(0);
                                windowedHeight = y.get(0);
                                windowedSizeKnown = true;
                            }
                        }
                        windowedMaximized = (SDL_GetWindowFlags(handle) & SDL_WINDOW_MAXIMIZED) != 0;
                    });
                }
            } else {
                width = windowedWidth;
                height = windowedHeight;
            }
            boolean exclusive = isExclusiveFullscreen();
            borderlessRefits = 0;
            if (fullscreen && isOverhangFullscreen()) {
                enterBorderless();
                return;
            }
            if (borderless) {
                exitBorderless();
                this.fullscreen = fullscreen;
            }
            if (fullscreen && exclusive &&
                MainThread.call(() -> (
                    SDL_GetWindowFlags(handle) & SDL_WINDOW_FULLSCREEN) != 0
                    && SDL_GetWindowFullscreenMode(handle) == null
                )
                && MainThread.call(() -> SDL_SetWindowFullscreen(handle, false))
            ) {
                awaitFullscreen(false);
            }
            boolean changed = MainThread.call(() -> {
                if (fullscreen) {
                    try (MemoryStack ms = stackPush()) {
                        if (!SDL_SetWindowFullscreenMode(handle, exclusive ? exclusiveDisplayMode(ms) : null)) {
                            Pylon.LOG.log(Level.WARNING, "Failed to set fullscreen display mode: " + SDL_GetError());
                        }
                    }
                }
                if (!SDL_SetWindowFullscreen(handle, fullscreen)) {
                    Pylon.LOG.log(Level.WARNING, "Failed to set fullscreen: " + SDL_GetError());
                    return false;
                }
                return (SDL_GetWindowFlags(handle) & SDL_WINDOW_HIDDEN) == 0;
            });
            if (changed) {
                awaitFullscreen(fullscreen);
            }
            if (!fullscreen) {
                MainThread.run(() -> restoreWindowed(wasFullscreen));
            }
            updateSizeAfterModeChange();
        } catch (Throwable t) {
            Pylon.LOG.log(Level.WARNING, "Failed to set fullscreen: ", t);
        }
    }

    private void enterBorderless() throws InterruptedException {
        requireSurface().finish();
        if (MainThread.call(() -> (SDL_GetWindowFlags(handle) & SDL_WINDOW_FULLSCREEN) != 0
            && SDL_SetWindowFullscreen(handle, false))) {
            awaitFullscreen(false);
        }
        borderless = true;
        MainThread.run(() -> {
            try (MemoryStack ms = stackPush()) {
                int display = currentDisplay();
                SDL_Rect bounds = SDL_Rect.malloc(ms);
                check(SDL_GetDisplayBounds(display, bounds));
                if ((SDL_GetWindowFlags(handle) & SDL_WINDOW_MAXIMIZED) != 0) {
                    SDL_RestoreWindow(handle);
                    SDL_SyncWindow(handle);
                    IntBuffer a = ms.mallocInt(1);
                    IntBuffer b = ms.mallocInt(1);
                    if (SDL_GetWindowPosition(handle, a, b)) {
                        windowedX = a.get(0);
                        windowedY = b.get(0);
                    }
                    if (SDL_GetWindowSize(handle, a, b)) {
                        floatingWidth = a.get(0);
                        floatingHeight = b.get(0);
                    }
                    if (SDL_GetDisplayForWindow(handle) != display) {
                        windowedX = Math.max(bounds.x(), bounds.x() + (bounds.w() - floatingWidth) / 2);
                        windowedY = Math.max(bounds.y(), bounds.y() + (bounds.h() - floatingHeight) / 2);
                    }
                }
                SDL_SetWindowResizable(handle, false);
                SDL_SetWindowBordered(handle, false);
                paddingTop = overhangTop(display, bounds) ? 1 : 0;
                paddingRight = 1 - paddingTop;
                check(SDL_SetWindowPosition(handle, bounds.x(), bounds.y() - paddingTop));
                check(SDL_SetWindowSize(handle, bounds.w() + paddingRight, bounds.h() + paddingTop));
            }
        });
        fullscreen = true;
        restoreWindowedPosition = true;
        updateSizeAfterModeChange();
    }

    private boolean borderlessMisplaced() {
        if (!borderless || (SDL_GetWindowFlags(handle) & (SDL_WINDOW_HIDDEN | SDL_WINDOW_MINIMIZED | SDL_WINDOW_FULLSCREEN)) != 0) {
            return false;
        }
        try (MemoryStack ms = stackPush()) {
            IntBuffer x = ms.mallocInt(1);
            IntBuffer y = ms.mallocInt(1);
            IntBuffer w = ms.mallocInt(1);
            IntBuffer h = ms.mallocInt(1);
            SDL_Rect bounds = SDL_Rect.malloc(ms);
            if (!SDL_GetWindowPosition(handle, x, y) || !SDL_GetWindowSize(handle, w, h)
                || !SDL_GetDisplayBounds(currentDisplay(), bounds)) {
                return false;
            }
            return x.get(0) != bounds.x() || y.get(0) != bounds.y() - paddingTop
                || w.get(0) != bounds.w() + paddingRight || h.get(0) != bounds.h() + paddingTop;
        }
    }

    private void exitBorderless() {
        borderless = false;
        refitBorderless = false;
        borderlessMoved = false;
        paddingRight = 0;
        paddingTop = 0;
        MainThread.run(() -> {
            SDL_SetWindowBordered(handle, true);
            SDL_SetWindowResizable(handle, resizable);
        });
    }

    private void restoreWindowed(boolean wasFullscreen) {
        boolean maximize = restoreWindowedPosition && windowedMaximized;
        int targetWidth = maximize ? floatingWidth : windowedWidth;
        int targetHeight = maximize ? floatingHeight : windowedHeight;
        boolean center = false;
        if (!restoreWindowedPosition && !wasFullscreen && !locationSet) {
            try (MemoryStack ms = stackPush()) {
                IntBuffer curW = ms.mallocInt(1);
                IntBuffer curH = ms.mallocInt(1);
                center = SDL_GetWindowSize(handle, curW, curH)
                    && (curW.get(0) != targetWidth || curH.get(0) != targetHeight);
            }
        }
        SDL_SetWindowSize(handle, targetWidth, targetHeight);
        if (restoreWindowedPosition) {
            restoreWindowedPosition = false;
            try (MemoryStack ms = stackPush()) {
                SDL_Point point = SDL_Point.malloc(ms).set(windowedX, windowedY);
                SDL_Rect bounds = SDL_Rect.malloc(ms);
                if (SDL_GetDisplayBounds(SDL_GetDisplayForPoint(point), bounds) && SDL_PointInRect(point, bounds)) {
                    SDL_SetWindowPosition(handle, windowedX, windowedY);
                } else {
                    SDL_SetWindowPosition(handle, SDL_WINDOWPOS_CENTERED, SDL_WINDOWPOS_CENTERED);
                }
            }
            if (maximize) {
                SDL_MaximizeWindow(handle);
            }
        } else if (center) {
            int centered = SDL_WINDOWPOS_CENTERED_DISPLAY(currentDisplay());
            SDL_SetWindowPosition(handle, centered, centered);
        }
    }

    private static boolean overhangTop(int display, SDL_Rect bounds) {
        IntBuffer displays = SDL_GetDisplays();
        if (displays == null) {
            return false;
        }
        try (MemoryStack ms = stackPush()) {
            SDL_Rect other = SDL_Rect.malloc(ms);
            int right = bounds.x() + bounds.w();
            int bottom = bounds.y() + bounds.h();
            boolean rightTaken = false;
            boolean topTaken = false;
            for (int i = 0; i < displays.limit(); i++) {
                int id = displays.get(i);
                if (id == display || !SDL_GetDisplayBounds(id, other)) {
                    continue;
                }
                rightTaken |= Math.abs(other.x() - right) <= 5 && other.y() < bottom && bounds.y() < other.y() + other.h();
                topTaken |= Math.abs(other.y() + other.h() - bounds.y()) <= 5 && other.x() < right && bounds.x() < other.x() + other.w();
            }
            return rightTaken && !topTaken;
        } finally {
            SDLStdinc.SDL_free(displays);
        }
    }

    private int pixelPadding(int padding) {
        return padding == 0 ? 0 : Math.max(1, Math.round(padding * SDL_GetWindowPixelDensity(handle)));
    }

    int paddingTop() {
        return paddingTop;
    }

    private void updateSizeAfterModeChange() {
        MainThread.run(() -> {
            try (MemoryStack ms = stackPush()) {
                IntBuffer width = ms.mallocInt(1);
                IntBuffer height = ms.mallocInt(1);
                check(SDL_GetWindowSize(handle, width, height));
                resizeCallback(handle, width.get(0), height.get(0));
                check(SDL_GetWindowSizeInPixels(handle, width, height));
                onFramebufferResize(handle, width.get(0), height.get(0));
            }
        });
        windowResized = true;
        resizePending = true;
    }

    private void awaitFullscreen(boolean fullscreen) throws InterruptedException {
        for (int i = 0; i < 250 && MainThread.call(() -> {
            SDL_PumpEvents();
            return (SDL_GetWindowFlags(handle) & SDL_WINDOW_FULLSCREEN) != 0;
        }) != fullscreen; i++) {
            Thread.sleep(10);
        }
    }

    private SDL_DisplayMode exclusiveDisplayMode(MemoryStack ms) {
        int display = currentDisplay();
        DisplayMode mode = fullscreenDisplayMode;
        if (mode != null) {
            SDL_DisplayMode closest = SDL_DisplayMode.malloc(ms);
            if (SDL_GetClosestFullscreenDisplayMode(display, mode.getWidth(), mode.getHeight(), Math.max(0, mode.getFrequency()), highPixelDensity, closest)) {
                if (highPixelDensity) {
                    preferHighestDensity(display, closest);
                }
                return closest;
            }
            if (isCreated()) {
                Pylon.LOG.log(Level.WARNING, "No fullscreen display mode matching " + mode + ", using desktop mode");
            }
        }
        return SDL_GetDesktopDisplayMode(display);
    }

    private static void preferHighestDensity(int display, SDL_DisplayMode match) {
        PointerBuffer modes = SDL_GetFullscreenDisplayModes(display);
        if (modes == null) {
            return;
        }
        int w = match.w(), h = match.h();
        float refreshRate = match.refresh_rate();
        for (int i = 0; i < modes.limit(); i++) {
            SDL_DisplayMode mode = SDL_DisplayMode.create(modes.get(i));
            if (mode.w() == w && mode.h() == h && mode.refresh_rate() == refreshRate && mode.pixel_density() > match.pixel_density()) {
                match.set(mode);
            }
        }
        SDLStdinc.SDL_free(modes);
    }

    private int currentDisplay() {
        int display = isCreated() ? SDL_GetDisplayForWindow(handle) : 0;
        return display != 0 ? display : SDL_GetPrimaryDisplay();
    }

    @NotNull
    public DisplayMode[] getAvailableDisplayModes() {
        int currDisplay = currentDisplay();
        if (currDisplay == 0) {
            return new DisplayMode[0];
        }

        PointerBuffer buf = SDL_GetFullscreenDisplayModes(currDisplay);
        if (buf == null) {
            throw new IllegalStateException("No display modes found");
        }

        DisplayMode[] modes = new DisplayMode[buf.limit()];
        for (int i = 0; i < modes.length; i++) {
            long mode = buf.get(i);
            modes[i] = new DisplayMode(
                SDL_DisplayMode.nw(mode), SDL_DisplayMode.nh(mode),
                SDL_PixelFormatDetails.nbits_per_pixel(SDLPixels.nSDL_GetPixelFormatDetails(SDL_DisplayMode.nformat(mode))),
                Math.round(SDL_DisplayMode.nrefresh_rate(mode))
            );
        }
        SDLStdinc.SDL_free(buf);
        return modes;
    }

    public void destroy() {
        Keyboard.destroy();
        Mouse.destroy();
        if (handle > 0) {
            setTextInputActive(false);
        }
        if (surface != null) {
            surface.destroy();
            surface = null;
        }
        handle = -1L;
        textInputX = -1;
        MainThread.run(() -> {
            if (SDL_WasInit(SDL_INIT_VIDEO) != 0) {
                SDL_QuitSubSystem(SDL_INIT_VIDEO);
            }
            SDL_Quit();
        });
        if (event != null) {
            event.free();
            event = null;
            windowEvent = null;
        }
        videoInitialized = false;
        try (MemoryStack stack = stackPush()) {
            PointerBuffer funcs = stack.mallocPointer(4);

            nSDL_GetMemoryFunctions(
                memAddress(funcs, 0),
                memAddress(funcs, 1),
                memAddress(funcs, 2),
                memAddress(funcs, 3)
            );

            for (int i = 0; i < 4; i++) {
                Callback.free(funcs.get(i));
            }
        }
    }

    public boolean isCreated() {
        return handle > 0;
    }

    public boolean isActive() {
        return focused;
    }

    public void setResizable(boolean isResizable) {
        resizable = isResizable;
        if (isCreated() && !borderless) {
            MainThread.run(() -> SDL_SetWindowResizable(handle, resizable));
        }
    }

    public void setVSyncEnabled(boolean enabled) {
        if (surface != null) {
            surface.setVSyncEnabled(enabled);
        }
    }

    public void setLocation(int x, int y) {
        if (borderless) {
            locationSet = true;
            windowedX = x;
            windowedY = y;
        } else if (isCreated()) {
            locationSet = true;
            MainThread.run(() -> check(SDL_SetWindowPosition(handle, x, y)));
        }
    }

    public boolean wasResized() {
        resizeChecked = true;
        return windowResized;
    }

    public boolean isVisible() {
        return !minimized;
    }

    private void resizeCallback(long window, int width, int height) {
        if (window == handle) {
            windowResized = true;
            this.width = width - paddingRight;
            this.height = height - paddingTop;
        }
    }

    public void makeCurrent() {
        requireSurface().makeCurrent();
    }

    public void swapBuffers() {
        requireSurface().swapBuffers();
    }

    private GpuSurface requireSurface() {
        if (surface == null) {
            throw new IllegalStateException("Display has not been created");
        }
        return surface;
    }

    private final class SurfaceDrawable implements Drawable {
        @Override
        public boolean isCurrent() {
            return false;
        }

        @Override
        public void makeCurrent() {
            DisplaySdl.this.makeCurrent();
        }

        @Override
        public void releaseContext() {
            requireSurface().releaseCurrent();
        }

        @Override
        public void destroy() {
        }
    }

    private FullscreenMode fullscreenMode = getEnum("pylon.fullscreen", FullscreenMode.class, FullscreenMode.BORDERLESS);
    private DisplayMode fullscreenDisplayMode;
    private boolean rawInput = getBool("pylon.rawInput", !Boolean.getBoolean("pylon.rawInput.disable"));
    private boolean highPixelDensity = getBool("pylon.highDpi", false);
    private boolean imeEnabled = getBool("pylon.ime", true);

    public enum FullscreenMode {
        /// SDL's borderless mode.
        BORDERLESS,

        /// Makes the window overhang the display by 1px, which avoids driver optimizations.
        /// Only takes effect on Windows, other platforms use [#BORDERLESS].
        OVERHANG,

        /// Exclusive fullscreen, switching the display to [#setFullscreenDisplayMode(DisplayMode)]
        /// or the desktop mode if none is set.
        EXCLUSIVE
    }

    public FullscreenMode getFullscreenMode() {
        return fullscreenMode;
    }

    /// Sets the fullscreen mode.
    /// If the game is fullscreen, the new mode is applied immediately.
    public void setFullscreenMode(FullscreenMode mode) {
        if (fullscreenMode == mode) {
            return;
        }

        fullscreenMode = mode;
        if (isCreated() && fullscreen) {
            setFullscreen(true);
        }
    }

    public boolean isExclusiveFullscreen() {
        return fullscreenMode == FullscreenMode.EXCLUSIVE;
    }

    /// @deprecated Use [#setFullscreenMode].
    @Deprecated
    public void setExclusiveFullscreen(boolean exclusiveFullscreen) {
        if (exclusiveFullscreen) {
            setFullscreenMode(FullscreenMode.EXCLUSIVE);
        } else if (isExclusiveFullscreen()) {
            setFullscreenMode(FullscreenMode.BORDERLESS);
        }
    }

    public boolean isOverhangFullscreen() {
        return fullscreenMode == FullscreenMode.OVERHANG
            && Platform.CURRENT == Platform.WINDOWS;
    }

    public void setFullscreenDisplayMode(@Nullable DisplayMode mode) {
        this.fullscreenDisplayMode = mode;
    }

    @Nullable
    public DisplayMode getFullscreenDisplayMode() {
        return fullscreenDisplayMode;
    }

    public boolean isRawInput() {
        return rawInput;
    }

    /// Sets whether to use raw mouse input.
    /// Takes effect immediately.
    public void setRawInput(boolean rawInput) {
        this.rawInput = rawInput;
        String value = rawInput ? "0" : "1";
        hints.put(SDLHints.SDL_HINT_MOUSE_RELATIVE_SYSTEM_SCALE, value);
        if (videoInitialized) {
            MainThread.run(() -> check(SDLHints.SDL_SetHint(SDLHints.SDL_HINT_MOUSE_RELATIVE_SYSTEM_SCALE, value)));
        }
    }

    public boolean isImeEnabled() {
        return imeEnabled;
    }

    /// Sets whether IME is enabled.
    /// Takes effect immediately.
    public void setImeEnabled(boolean imeEnabled) {
        this.imeEnabled = imeEnabled;
        if (!imeEnabled && handle > 0 && textInputActive) {
            MainThread.run(() -> check(SDLKeyboard.SDL_ClearComposition(handle)));
        }
        updateTextInputState();
    }

    public boolean isHighPixelDensity() {
        return highPixelDensity;
    }

    /// Sets [SDLVideo#SDL_PROP_WINDOW_CREATE_HIGH_PIXEL_DENSITY_BOOLEAN] for window creation.
    /// @throws IllegalStateException if the display has already been created
    public void setHighPixelDensity(boolean highPixelDensity) {
        if (isCreated()) {
            throw new IllegalStateException("Window properties cannot be set after Display is created");
        }
        this.highPixelDensity = highPixelDensity;
    }

    private static boolean getBool(String property, boolean fallback) {
        String value = System.getProperty(property);
        if (value == null) {
            return fallback;
        }
        value = value.trim();
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        warnInvalidProp(property, value, "true, false");
        return fallback;
    }

    private static <E extends Enum<E>> E getEnum(String property, Class<E> type, E fallback) {
        String value = System.getProperty(property);
        if (value == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            String expected = Arrays.toString(type.getEnumConstants()).toLowerCase(Locale.ROOT);
            warnInvalidProp(property, value, expected.substring(1, expected.length() - 1));
            return fallback;
        }
    }

    private static void warnInvalidProp(String property, String value, String expected) {
        Pylon.LOG.log(Level.WARNING, "Invalid value '" + value + "' for " + property + " (expected " + expected + ")");
    }
}
