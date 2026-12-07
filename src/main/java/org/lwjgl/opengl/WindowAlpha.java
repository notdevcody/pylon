package org.lwjgl.opengl;

import org.lwjgl.system.JNI;

import static org.lwjgl.opengl.GL11.GL_COMPILE;
import static org.lwjgl.opengl.GL11.GL_MAX_ATTRIB_STACK_DEPTH;
import static org.lwjgl.opengl.GL11.GL_SCISSOR_BIT;
import static org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11C.GL_COLOR_WRITEMASK;
import static org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER;
import static org.lwjgl.system.Checks.CHECKS;
import static org.lwjgl.system.Checks.check;
import static org.lwjgl.system.MemoryUtil.*;

public final class WindowAlpha {
    private static final int RED = 1;
    private static final int GREEN = 2;
    private static final int BLUE = 4;
    private static final int ALPHA = 8;
    private static final int DEFAULT = 16;
    private static final int SAVED_COLOR = 32;

    private static GLCapabilities window;
    private static boolean indexed;
    private static int mask;
    private static float clearRed;
    private static float clearGreen;
    private static float clearBlue;
    private static float clearAlpha;
    private static boolean drawDefault;
    private static boolean readDefault;
    private static int drawFramebuffer;
    private static boolean drawExt;
    private static boolean fresh;
    private static boolean compiling;
    private static boolean listDefault;
    private static int depth;
    private static int[] saved;
    private static float[] savedClear;

    private WindowAlpha() {}

    public static void start(GLCapabilities capabilities) {
        int limit = capabilities.glPushAttrib == NULL ? 0 : GL11C.glGetInteger(GL_MAX_ATTRIB_STACK_DEPTH);
        saved = new int[limit];
        savedClear = new float[limit * 4];
        indexed = capabilities.OpenGL30;
        mask = RED | GREEN | BLUE | ALPHA;
        clearRed = clearGreen = clearBlue = clearAlpha = 0f;
        drawDefault = readDefault = true;
        drawFramebuffer = 0;
        drawExt = false;
        fresh = compiling = false;
        depth = 0;
        window = capabilities;
        colorMask(capabilities, effectiveMask());
    }

    public static void stop() {
        window = null;
        compiling = false;
        depth = 0;
    }

    public static void present() {
        if (!current()) return;
        if (!fresh) fill(window);
        fresh = false;
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GLCapabilities caps = GL.getICD();
        if (!executing()) {
            JNI.callV(red, green, blue, alpha, caps.glColorMask);
            return;
        }
        mask = bits(red, green, blue, alpha);
        if (drawDefault && alpha && indexed) {
            JNI.callV(red, green, blue, true, caps.glColorMask);
            JNI.callV(0, red, green, blue, false, caps.glColorMaski);
        } else {
            JNI.callV(red, green, blue, alpha && !drawDefault, caps.glColorMask);
        }
    }

    public static void glColorMaski(int buf, boolean red, boolean green, boolean blue, boolean alpha) {
        long function = GL.getICD().glColorMaski;
        if (CHECKS) check(function);
        if (buf == 0 && executing()) {
            mask = bits(red, green, blue, alpha);
            alpha &= !drawDefault;
        }
        JNI.callV(buf, red, green, blue, alpha, function);
    }

    public static void glClearColor(float red, float green, float blue, float alpha) {
        if (executing()) {
            clearRed = red;
            clearGreen = green;
            clearBlue = blue;
            clearAlpha = alpha;
        }
        JNI.callV(red, green, blue, alpha, GL.getICD().glClearColor);
    }

    public static void glClear(int buffers) {
        GLCapabilities caps = GL.getICD();
        if ((buffers & GL_COLOR_BUFFER_BIT) == 0 || !executing() || !drawDefault) {
            JNI.callV(buffers, caps.glClear);
            return;
        }
        colorMask(caps, mask | ALPHA);
        JNI.callV(clearRed, clearGreen, clearBlue, 1f, caps.glClearColor);
        JNI.callV(buffers, caps.glClear);
        JNI.callV(clearRed, clearGreen, clearBlue, clearAlpha, caps.glClearColor);
        colorMask(caps, mask & ~ALPHA);
        fresh = true;
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        long function = GL.getICD().glBindFramebuffer;
        if (CHECKS) check(function);
        JNI.callV(target, framebuffer, function);
        if (current()) bound(target, framebuffer, false);
    }

    public static void glBindFramebufferEXT(int target, int framebuffer) {
        long function = GL.getICD().glBindFramebufferEXT;
        if (CHECKS) check(function);
        JNI.callV(target, framebuffer, function);
        if (current()) bound(target, framebuffer, true);
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int buffers, int filter) {
        long function = GL.getICD().glBlitFramebuffer;
        if (CHECKS) check(function);
        JNI.callV(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, buffers, filter, function);
        if (drawDefault && current()) fresh = false;
    }

    public static void glBlitFramebufferEXT(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int buffers, int filter) {
        long function = GL.getICD().glBlitFramebufferEXT;
        if (CHECKS) check(function);
        JNI.callV(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, buffers, filter, function);
        if (drawDefault && current()) fresh = false;
    }

    public static void glBlitNamedFramebuffer(int readName, int drawName, int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int buffers, int filter) {
        long function = GL.getICD().glBlitNamedFramebuffer;
        if (CHECKS) check(function);
        JNI.callV(readName, drawName, srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, buffers, filter, function);
        if (drawName == 0 && current()) fresh = false;
    }

    public static void nglInvalidateFramebuffer(int target, int numAttachments, long attachments) {
        long function = GL.getICD().glInvalidateFramebuffer;
        if (CHECKS) check(function);
        JNI.callPV(target, numAttachments, attachments, function);
        invalidated(target);
    }

    public static void glInvalidateFramebuffer(int target, int[] attachments) {
        long function = GL.getICD().glInvalidateFramebuffer;
        if (CHECKS) check(function);
        JNI.callPV(target, attachments.length, attachments, function);
        invalidated(target);
    }

    public static void nglInvalidateSubFramebuffer(int target, int numAttachments, long attachments, int x, int y, int width, int height) {
        long function = GL.getICD().glInvalidateSubFramebuffer;
        if (CHECKS) check(function);
        JNI.callPV(target, numAttachments, attachments, x, y, width, height, function);
        invalidated(target);
    }

    public static void glInvalidateSubFramebuffer(int target, int[] attachments, int x, int y, int width, int height) {
        long function = GL.getICD().glInvalidateSubFramebuffer;
        if (CHECKS) check(function);
        JNI.callPV(target, attachments.length, attachments, x, y, width, height, function);
        invalidated(target);
    }

    public static void glPushAttrib(int bits) {
        JNI.callV(bits, GL.getICD().glPushAttrib);
        if (!executing() || depth == saved.length) return;
        int entry = 0;
        if ((bits & GL_COLOR_BUFFER_BIT) != 0) {
            entry = SAVED_COLOR | mask | (drawDefault ? DEFAULT : 0);
            int base = depth * 4;
            savedClear[base] = clearRed;
            savedClear[base + 1] = clearGreen;
            savedClear[base + 2] = clearBlue;
            savedClear[base + 3] = clearAlpha;
        }
        saved[depth++] = entry;
    }

    public static void glPopAttrib() {
        JNI.callV(GL.getICD().glPopAttrib);
        if (!executing() || depth == 0) return;
        int entry = saved[--depth];
        if ((entry & SAVED_COLOR) != 0) {
            mask = entry & (RED | GREEN | BLUE | ALPHA);
            int base = depth * 4;
            clearRed = savedClear[base];
            clearGreen = savedClear[base + 1];
            clearBlue = savedClear[base + 2];
            clearAlpha = savedClear[base + 3];
            if (((entry & DEFAULT) != 0) != drawDefault && alpha()) colorMask(window, effectiveMask());
        }
    }

    public static void glNewList(int list, int mode) {
        JNI.callV(list, mode, GL.getICD().glNewList);
        if (mode == GL_COMPILE && !compiling && current()) {
            compiling = true;
            listDefault = drawDefault;
        }
    }

    public static void glEndList() {
        JNI.callV(GL.getICD().glEndList);
        if (!compiling || !current()) return;
        compiling = false;
        if (listDefault != drawDefault && alpha()) colorMask(window, effectiveMask());
    }

    public static void nglGetBooleanv(int pname, long params) {
        JNI.callPV(pname, params, GL.getICD().glGetBooleanv);
        if (pname == GL_COLOR_WRITEMASK && current()) memPutByte(params + 3, (byte) (alpha() ? 1 : 0));
    }

    public static void nglGetIntegerv(int pname, long params) {
        JNI.callPV(pname, params, GL.getICD().glGetIntegerv);
        if (pname == GL_COLOR_WRITEMASK && current()) memPutInt(params + 12, alpha() ? 1 : 0);
    }

    public static void nglGetFloatv(int pname, long params) {
        JNI.callPV(pname, params, GL.getICD().glGetFloatv);
        if (pname == GL_COLOR_WRITEMASK && current()) memPutFloat(params + 12, alpha() ? 1f : 0f);
    }

    public static void nglGetDoublev(int pname, long params) {
        JNI.callPV(pname, params, GL.getICD().glGetDoublev);
        if (pname == GL_COLOR_WRITEMASK && current()) memPutDouble(params + 24, alpha() ? 1d : 0d);
    }

    public static void glGetIntegerv(int pname, int[] params) {
        long function = GL.getICD().glGetIntegerv;
        if (CHECKS) {
            check(function);
            check(params, 1);
        }
        JNI.callPV(pname, params, function);
        if (pname == GL_COLOR_WRITEMASK && params.length > 3 && current()) params[3] = alpha() ? 1 : 0;
    }

    public static void glGetFloatv(int pname, float[] params) {
        long function = GL.getICD().glGetFloatv;
        if (CHECKS) {
            check(function);
            check(params, 1);
        }
        JNI.callPV(pname, params, function);
        if (pname == GL_COLOR_WRITEMASK && params.length > 3 && current()) params[3] = alpha() ? 1f : 0f;
    }

    public static void glGetDoublev(int pname, double[] params) {
        long function = GL.getICD().glGetDoublev;
        if (CHECKS) {
            check(function);
            check(params, 1);
        }
        JNI.callPV(pname, params, function);
        if (pname == GL_COLOR_WRITEMASK && params.length > 3 && current()) params[3] = alpha() ? 1d : 0d;
    }

    public static void nglGetBooleani_v(int target, int index, long data) {
        long function = GL.getICD().glGetBooleani_v;
        if (CHECKS) check(function);
        JNI.callPV(target, index, data, function);
        if (target == GL_COLOR_WRITEMASK && index == 0 && current()) memPutByte(data + 3, (byte) (alpha() ? 1 : 0));
    }

    public static void nglGetIntegeri_v(int target, int index, long data) {
        long function = GL.getICD().glGetIntegeri_v;
        if (CHECKS) check(function);
        JNI.callPV(target, index, data, function);
        if (target == GL_COLOR_WRITEMASK && index == 0 && current()) memPutInt(data + 12, alpha() ? 1 : 0);
    }

    public static void glGetIntegeri_v(int target, int index, int[] data) {
        long function = GL.getICD().glGetIntegeri_v;
        if (CHECKS) {
            check(function);
            check(data, 1);
        }
        JNI.callPV(target, index, data, function);
        if (target == GL_COLOR_WRITEMASK && index == 0 && data.length > 3 && current()) data[3] = alpha() ? 1 : 0;
    }

    private static void bound(int target, int framebuffer, boolean ext) {
        if (target == GL_FRAMEBUFFER || target == GL_READ_FRAMEBUFFER) {
            readDefault = framebuffer == 0;
        }
        if (target != GL_FRAMEBUFFER && target != GL_DRAW_FRAMEBUFFER) return;
        boolean wasDefault = drawDefault;
        drawFramebuffer = framebuffer;
        drawExt = ext;
        drawDefault = framebuffer == 0;
        if (drawDefault != wasDefault && alpha() && !compiling) colorMask(window, effectiveMask());
    }

    private static void invalidated(int target) {
        if ((target == GL_READ_FRAMEBUFFER ? readDefault : drawDefault) && current()) fresh = false;
    }

    private static void fill(GLCapabilities caps) {
        boolean push = depth < saved.length;
        if (!drawDefault) bindDraw(caps, 0);
        if (push) {
            JNI.callV(GL_SCISSOR_BIT, caps.glPushAttrib);
            JNI.callV(GL_SCISSOR_TEST, caps.glDisable);
        }
        colorMask(caps, ALPHA);
        JNI.callV(clearRed, clearGreen, clearBlue, 1f, caps.glClearColor);
        JNI.callV(GL_COLOR_BUFFER_BIT, caps.glClear);
        JNI.callV(clearRed, clearGreen, clearBlue, clearAlpha, caps.glClearColor);
        colorMask(caps, effectiveMask());
        if (push) JNI.callV(caps.glPopAttrib);
        if (!drawDefault) bindDraw(caps, drawFramebuffer);
    }

    private static void bindDraw(GLCapabilities caps, int framebuffer) {
        if (drawExt) {
            JNI.callV(caps.GL_EXT_framebuffer_blit ? GL_DRAW_FRAMEBUFFER : GL_FRAMEBUFFER, framebuffer, caps.glBindFramebufferEXT);
        } else {
            JNI.callV(GL_DRAW_FRAMEBUFFER, framebuffer, caps.glBindFramebuffer);
        }
    }

    private static void colorMask(GLCapabilities caps, int bits) {
        boolean red = (bits & RED) != 0;
        boolean green = (bits & GREEN) != 0;
        boolean blue = (bits & BLUE) != 0;
        boolean alpha = (bits & ALPHA) != 0;
        if (indexed) {
            JNI.callV(0, red, green, blue, alpha, caps.glColorMaski);
        } else {
            JNI.callV(red, green, blue, alpha, caps.glColorMask);
        }
    }

    private static int effectiveMask() {
        return drawDefault ? mask & ~ALPHA : mask;
    }

    private static boolean alpha() {
        return (mask & ALPHA) != 0;
    }

    private static int bits(boolean red, boolean green, boolean blue, boolean alpha) {
        return (red ? RED : 0) | (green ? GREEN : 0) | (blue ? BLUE : 0) | (alpha ? ALPHA : 0);
    }

    private static boolean current() {
        return window != null && GL.getCapabilities() == window;
    }

    private static boolean executing() {
        return !compiling && current();
    }
}
