package pl.tomgirl.pylon.window;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.PixelFormat;
import org.lwjgl.sdl.SDLPlatform;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import pl.tomgirl.pylon.Pylon;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.logging.Level;

import static org.lwjgl.sdl.SDLError.SDL_GetError;
import static org.lwjgl.sdl.SDLProperties.*;
import static org.lwjgl.sdl.SDLVideo.*;
import static org.lwjgl.system.MemoryUtil.memFree;

public class GlSurface implements GpuSurface {
    private static final float[] OPAQUE = {0f, 0f, 0f, 1f};

    private final PixelFormat pixelFormat;
    private long window;
    private long context;
    private boolean glInitialized;
    private boolean glLibraryLoaded;
    private static GLCapabilities icdCapabilities;
    private GLCapabilities capabilities;
    private boolean forceOpaqueAlpha;
    private boolean alphaFallback;
    private boolean legacyContext;
    private final float[] clearColor = new float[4];
    private boolean restoreClearColor;
    private boolean clearedOpaque;
    private boolean blitMasked;

    public GlSurface(PixelFormat pixelFormat) {
        this.pixelFormat = pixelFormat;
    }

    @Override
    public long createWindow(String title, int width, int height, boolean resizable) {
        if (window != 0) {
            throw new IllegalStateException("Surface has already been created");
        }

        try {
            MainThread.run(() -> createSdlWindow(title, width, height, resizable));
            context = SDL_GL_CreateContext(window);
            if (context == 0 && requestsVersion()) {
                return retryLegacy(title, width, height, resizable);
            }
            check(context);
            Configuration.OPENGL_EXPLICIT_INIT.set(true);
            GL.create(SDLVideo::SDL_GL_GetProcAddress);
            glInitialized = true;
            capabilities = GL.createCapabilities(MemoryUtil::memCallocPointer);
            if (icdCapabilities == null) {
                icdCapabilities = capabilities;
            }
            if (requestsVersion() && (!capabilities.OpenGL32 || capabilities.glClientActiveTexture == MemoryUtil.NULL)) {
                return retryLegacy(title, width, height, resizable);
            }
            if (!capabilities.OpenGL13 && !capabilities.GL_ARB_multitexture) {
                Pylon.LOG.log(Level.SEVERE, "OpenGL 1.3 or GL_ARB_multitexture is missing, the driver only provides OpenGL "
                    + GL11.glGetString(GL11.GL_VERSION) + " (" + GL11.glGetString(GL11.GL_RENDERER)
                    + "). Game versions that use multitexturing will crash. Install the graphics driver for your GPU.");
            }
            if (isDeepColorWithoutAlpha()) {
                destroy();
                alphaFallback = true;
                return createWindow(title, width, height, resizable);
            }
            forceOpaqueAlpha = pixelFormat.getAlphaBits() == 0
                && capabilities.OpenGL30
                && "Windows".equals(SDLPlatform.SDL_GetPlatform())
                && glAttribute(SDL_GL_ALPHA_SIZE) > 0;
            return window;
        } catch (RuntimeException | Error throwable) {
            destroy();
            throw throwable;
        }
    }

    private long retryLegacy(String title, int width, int height, boolean resizable) {
        destroy();
        legacyContext = true;
        return createWindow(title, width, height, resizable);
    }

    private boolean requestsVersion() {
        return !legacyContext && !"macOS".equals(SDLPlatform.SDL_GetPlatform());
    }

    private void createSdlWindow(String title, int width, int height, boolean resizable) {
        String libraryName = Configuration.OPENGL_LIBRARY_NAME.get();
        if (libraryName != null) {
            check(SDL_GL_LoadLibrary(libraryName));
            glLibraryLoaded = true;
        }
        int properties = (int) check(SDL_CreateProperties());
        try {
            check(SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_X_NUMBER, SDL_WINDOWPOS_CENTERED));
            check(SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_Y_NUMBER, SDL_WINDOWPOS_CENTERED));
            check(SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_WIDTH_NUMBER, width));
            check(SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_HEIGHT_NUMBER, height));
            check(SDL_SetStringProperty(properties, SDL_PROP_WINDOW_CREATE_TITLE_STRING, title));
            check(SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_OPENGL_BOOLEAN, true));
            check(SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_HIDDEN_BOOLEAN, true));
            check(SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_RESIZABLE_BOOLEAN, resizable));
            check(SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_HIGH_PIXEL_DENSITY_BOOLEAN, DisplaySdl.instance().isHighPixelDensity()));

            configureContext();
            window = check(SDL_CreateWindowWithProperties(properties));
        } finally {
            SDL_DestroyProperties(properties);
        }
    }

    private void configureContext() {
        if (requestsVersion()) {
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3));
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 2));
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_COMPATIBILITY));
        } else if (legacyContext) {
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 2));
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 1));
            check(SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, 0));
        }
        check(SDL_GL_SetAttribute(SDL_GL_DOUBLEBUFFER, 1));
        check(SDL_GL_SetAttribute(SDL_GL_ALPHA_SIZE, alphaFallback ? 8 : pixelFormat.getAlphaBits()));
        check(SDL_GL_SetAttribute(SDL_GL_DEPTH_SIZE, pixelFormat.getDepthBits()));
        check(SDL_GL_SetAttribute(SDL_GL_STENCIL_SIZE, pixelFormat.getStencilBits()));
        check(SDL_GL_SetAttribute(SDL_GL_STEREO, pixelFormat.isStereo() ? 1 : 0));
    }

    private boolean isDeepColorWithoutAlpha() {
        if (alphaFallback || pixelFormat.getAlphaBits() != 0 || !"Windows".equals(SDLPlatform.SDL_GetPlatform())) {
            return false;
        }
        return glAttribute(SDL_GL_RED_SIZE) > 8;
    }

    private static int glAttribute(int attribute) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer value = stack.mallocInt(1);
            return SDL_GL_GetAttribute(attribute, value) ? value.get(0) : 0;
        }
    }

    @Override
    public void makeCurrent() {
        if ("macOS".equals(SDLPlatform.SDL_GetPlatform())
            && SDL_GL_GetCurrentContext() == context
            && SDL_GL_GetCurrentWindow() == window
            && GL11.glGetString(GL11.GL_VERSION) == null
        ) {
            check(SDL_GL_MakeCurrent(window, 0));
        }
        check(SDL_GL_MakeCurrent(window, context));
        GL.setCapabilities(capabilities);
    }

    @Override
    public void releaseCurrent() {
        check(SDL_GL_MakeCurrent(window, 0));
        GL.setCapabilities(null);
    }

    @Override
    public void swapBuffers() {
        if (forceOpaqueAlpha && !(clearedOpaque && blitMasked) && !isWindowFocused()) {
            fillAlpha();
        }
        clearedOpaque = false;
        blitMasked = false;
        check(SDL_GL_SwapWindow(window));
    }

    @Override
    public void beginFrameClear() {
        if (!forceOpaqueAlpha || isWindowFocused() || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != 0) {
            return;
        }
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            if (mask.get(3) == 0) {
                return;
            }
        }
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
        if (clearColor[3] != 1f) {
            GL11.glClearColor(clearColor[0], clearColor[1], clearColor[2], 1f);
            restoreClearColor = true;
        }
        clearedOpaque = true;
    }

    @Override
    public void endFrameClear() {
        if (restoreClearColor) {
            restoreClearColor = false;
            GL11.glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
        }
    }

    @Override
    public void framebufferBlit() {
        blitMasked = clearedOpaque && GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == 0;
    }

    private boolean isWindowFocused() {
        return (SDL_GetWindowFlags(window) & SDL_WINDOW_INPUT_FOCUS) != 0;
    }

    private void fillAlpha() {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glColorMask(false, false, false, true);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, OPAQUE);
        GL11.glColorMask(true, true, true, true);
    }

    @Override
    public void setVSyncEnabled(boolean enabled) {
        if (context != 0) {
            check(SDL_GL_SetSwapInterval(enabled ? 1 : 0));
        }
    }

    @Override
    public void destroy() {
        if (capabilities != null) {
            if (capabilities != icdCapabilities) {
                memFree(capabilities.getAddressBuffer());
            }
            GL.setCapabilities(null);
            capabilities = null;
            forceOpaqueAlpha = false;
        }
        if (glInitialized) {
            GL.destroy();
            glInitialized = false;
        }
        if (context != 0) {
            SDL_GL_DestroyContext(context);
            context = 0;
        }
        if (window != 0) {
            MainThread.run(() -> SDL_DestroyWindow(window));
            window = 0;
        }
        if (glLibraryLoaded) {
            MainThread.run(SDLVideo::SDL_GL_UnloadLibrary);
            glLibraryLoaded = false;
        }
    }

    private static void check(boolean success) {
        if (!success) {
            throw new IllegalStateException("SDL error encountered: " + SDL_GetError());
        }
    }

    private static long check(long pointer) {
        if (pointer == 0) {
            throw new IllegalStateException("SDL error encountered: " + SDL_GetError());
        }
        return pointer;
    }
}
