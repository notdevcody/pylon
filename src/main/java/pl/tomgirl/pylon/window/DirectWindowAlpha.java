package pl.tomgirl.pylon.window;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL30.*;

public final class DirectWindowAlpha {
    public static final String EXPERIMENT_PROPERTY = "pylon.experimentalArgentumOpacity";
    private static final ThreadLocal<DirectWindowAlpha> STATE = ThreadLocal.withInitial(DirectWindowAlpha::new);
    private long window;
    private boolean active;
    private boolean logged;
    private boolean loggedNonDirect;
    private boolean loggedClearRejected;
    private boolean loggedInvalidation;
    private boolean loggedSwapRejected;
    private Object client;
    private Method directRendering;
    private int framebuffer;
    private final int[] attributeMasks = new int[64];
    private int attributeDepth;
    private boolean red, green, blue, alpha;

    private DirectWindowAlpha() {}

    public static void configure(long window, boolean eligible) {
        DirectWindowAlpha s = STATE.get();
        s.window = eligible ? window : 0;
        s.active = false;
        s.logged = false;
        s.loggedNonDirect = false;
        s.loggedClearRejected = false;
        s.loggedInvalidation = false;
        s.loggedSwapRejected = false;
    }

    public static void clearWorld(int bits, Runnable clear) {
        DirectWindowAlpha s = STATE.get();
        if (s.window == 0 || (bits & GL_COLOR_BUFFER_BIT) == 0) {
            clear.run();
            return;
        }
        if (!s.isRenderingDirect()) {
            if (!s.loggedNonDirect) {
                System.err.println("[Argentum opacity] A world frame used the offscreen path; using the compatibility clear");
                s.loggedNonDirect = true;
            }
            clear.run();
            return;
        }
        if (s.active) s.stop();
        int drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int drawBuffer = glGetInteger(GL_DRAW_BUFFER);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        boolean stereo = glGetBoolean(GL_STEREO);
        int srcBlend = glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_RGB);
        int dstBlend = glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_RGB);
        if (drawFramebuffer != 0 || !isBackBuffer(drawBuffer) || scissor || stereo
            || dependsOnDestinationAlpha(srcBlend) || dependsOnDestinationAlpha(dstBlend)) {
            if (!s.loggedClearRejected) {
                System.err.println("[Argentum opacity] Direct world clear rejected: framebuffer=" + drawFramebuffer
                    + ", drawBuffer=0x" + Integer.toHexString(drawBuffer) + ", scissor=" + scissor
                    + ", stereo=" + stereo + ", RGB blend=" + srcBlend + "/" + dstBlend);
                s.loggedClearRejected = true;
            }
            clear.run();
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer oldColor = stack.mallocFloat(4);
            glGetFloatv(GL_COLOR_CLEAR_VALUE, oldColor);
            s.readMask();
            s.framebuffer = 0;
            glClearColor(oldColor.get(0), oldColor.get(1), oldColor.get(2), 1.0f);
            GL30C.glColorMaski(0, s.red, s.green, s.blue, true);
            try {
                clear.run();
                s.active = true;
            } finally {
                glClearColor(oldColor.get(0), oldColor.get(1), oldColor.get(2), oldColor.get(3));
                s.applyMask();
            }
        }
    }

    public static void resetFrame(Object client) {
        DirectWindowAlpha s = STATE.get();
        if (s.active) s.stop();
        if (s.client == client || s.window == 0) return;
        s.client = client;
        try {
            s.directRendering = client.getClass().getMethod("argentum$isRenderingDirect");
        } catch (NoSuchMethodException unavailable) {
            s.directRendering = null;
        }
    }

    private boolean isRenderingDirect() {
        if (directRendering == null) return false;
        try {
            return Boolean.TRUE.equals(directRendering.invoke(client));
        } catch (ReflectiveOperationException unavailable) {
            directRendering = null;
            return false;
        }
    }

    private static boolean isBackBuffer(int buffer) {
        return buffer == GL_BACK || buffer == GL_BACK_LEFT;
    }

    public static boolean consume(long window) {
        DirectWindowAlpha s = STATE.get();
        if (!s.active) return false;
        boolean opaque = s.window == window && s.framebuffer == 0
            && glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == 0
            && isBackBuffer(glGetInteger(GL_DRAW_BUFFER)) && !s.actualAlphaMask();
        s.stop();
        if (!opaque && !s.loggedSwapRejected) {
            System.err.println("[Argentum opacity] Window state no longer matched the direct clear at swap; using the compatibility clear");
            s.loggedSwapRejected = true;
        }
        if (opaque && !s.logged) {
            System.err.println("[Argentum opacity] Using opaque direct world clear (no separate alpha pass)");
            s.logged = true;
        }
        return opaque;
    }

    public static void colorMask(boolean r, boolean g, boolean b, boolean a) {
        DirectWindowAlpha s = STATE.get();
        GL11C.glColorMask(r, g, b, a);
        if (!s.active) return;
        s.red = r;
        s.green = g;
        s.blue = b;
        s.alpha = a;
        if (s.framebuffer == 0 && a) s.applyMask();
    }

    public static void bindFramebuffer(int target, int id) {
        GL30C.glBindFramebuffer(target, id);
        onFramebufferBind(target, id);
    }

    public static void bindFramebufferExt(int target, int id) {
        EXTFramebufferObject.glBindFramebufferEXT(target, id);
        onFramebufferBind(target, id);
    }

    private static void onFramebufferBind(int target, int id) {
        DirectWindowAlpha s = STATE.get();
        if (s.active && (target == GL_FRAMEBUFFER || target == GL_DRAW_FRAMEBUFFER) && s.framebuffer != id) {
            s.framebuffer = id;
            s.applyMask();
        }
    }

    public static void pushAttrib(int bits) {
        DirectWindowAlpha s = STATE.get();
        if (s.attributeDepth == s.attributeMasks.length) {
            if (s.active) s.stop();
            GL11.glPushAttrib(bits);
            return;
        }
        s.attributeMasks[s.attributeDepth++] = bits;
        boolean color = s.active && s.framebuffer == 0 && (bits & GL_COLOR_BUFFER_BIT) != 0;
        if (color) GL30C.glColorMaski(0, s.red, s.green, s.blue, s.alpha);
        GL11.glPushAttrib(bits);
        if (color) s.applyMask();
    }

    public static void popAttrib() {
        GL11.glPopAttrib();
        DirectWindowAlpha s = STATE.get();
        boolean color = s.attributeDepth > 0 && (s.attributeMasks[--s.attributeDepth] & GL_COLOR_BUFFER_BIT) != 0;
        if (s.active && color) {
            s.readMask();
            s.applyMask();
        }
    }

    public static void drawBuffer(int buffer) {
        if (!isBackBuffer(buffer)) invalidateWindow("draw buffer change");
        GL11C.glDrawBuffer(buffer);
    }

    public static void invalidateWindow(String reason) {
        DirectWindowAlpha s = STATE.get();
        if (s.active && s.framebuffer == 0) {
            if (!s.loggedInvalidation) {
                System.err.println("[Argentum opacity] Direct alpha invalidated by " + reason + "; using the compatibility clear");
                s.loggedInvalidation = true;
            }
            s.stop();
        }
    }

    public static void blendFunc(int source, int destination) {
        if (dependsOnDestinationAlpha(source) || dependsOnDestinationAlpha(destination)) invalidateWindow("destination-alpha RGB blending");
        GL11C.glBlendFunc(source, destination);
    }

    public static void blendFuncSeparate(int source, int destination, int sourceAlpha, int destinationAlpha) {
        if (dependsOnDestinationAlpha(source) || dependsOnDestinationAlpha(destination)) invalidateWindow("destination-alpha RGB blending");
        org.lwjgl.opengl.GL14C.glBlendFuncSeparate(source, destination, sourceAlpha, destinationAlpha);
    }

    private static boolean dependsOnDestinationAlpha(int factor) {
        return factor == GL_DST_ALPHA || factor == GL_ONE_MINUS_DST_ALPHA || factor == GL_SRC_ALPHA_SATURATE;
    }

    private void applyMask() {
        GL30C.glColorMaski(0, red, green, blue, alpha && !(active && framebuffer == 0));
    }

    private void stop() {
        active = false;
        applyMask();
    }

    private void readMask() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            red = mask.get(0) != 0;
            green = mask.get(1) != 0;
            blue = mask.get(2) != 0;
            alpha = mask.get(3) != 0;
        }
    }

    private boolean actualAlphaMask() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            return mask.get(3) != 0;
        }
    }
}
