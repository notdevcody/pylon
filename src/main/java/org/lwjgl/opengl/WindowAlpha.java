package org.lwjgl.opengl;

import org.lwjgl.system.JNI;

import java.util.Arrays;
import java.util.Objects;

import static org.lwjgl.opengl.GL11.GL_COMPILE;
import static org.lwjgl.opengl.GL11.GL_MAX_ATTRIB_STACK_DEPTH;
import static org.lwjgl.opengl.GL11.GL_SCISSOR_BIT;
import static org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11C.GL_COLOR_WRITEMASK;
import static org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL20C.GL_MAX_DRAW_BUFFERS;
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
    private static final int ALL = RED | GREEN | BLUE | ALPHA;
    private static final int DEFAULT = 16;
    private static final int SAVED_COLOR = 32;
    private static final int UNIFORM = 64;

    private static GLCapabilities window;
    private static byte[] masks;
    private static boolean uniform;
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
    private static boolean writingOpaque;
    private static int depth;
    private static int[] saved;
    private static byte[] savedMasks;
    private static float[] savedClear;

    private WindowAlpha() {}

    public static void start(GLCapabilities capabilities) {
        int limit = capabilities.glPushAttrib == NULL ? 0 : GL11C.glGetInteger(GL_MAX_ATTRIB_STACK_DEPTH);
        int buffers = capabilities.glColorMaski != NULL ? Math.max(1, GL11C.glGetInteger(GL_MAX_DRAW_BUFFERS)) : 1;
        saved = new int[limit];
        savedMasks = new byte[limit * buffers];
        savedClear = new float[limit * 4];
        masks = new byte[buffers];
        masks[0] = ALL;
        uniform = true;
        clearRed = clearGreen = clearBlue = clearAlpha = 0f;
        drawDefault = readDefault = true;
        drawFramebuffer = 0;
        drawExt = false;
        fresh = compiling = writingOpaque = false;
        depth = 0;
        window = capabilities;
        plainMask(capabilities, masks[0] & ~ALPHA);
    }

    public static void stop() {
        window = null;
        compiling = false;
        writingOpaque = false;
        depth = 0;
    }

    public static void present() {
        if (!current()) return;
        if (!fresh) fill(window);
        fresh = false;
    }

    public static void writeOpaque(Runnable draw) {
        Objects.requireNonNull(draw, "draw");
        if (!executing() || !drawDefault || writingOpaque) {
            draw.run();
            return;
        }
        writingOpaque = true;
        plainMask(window, masks[0] | ALPHA);
        try {
            draw.run();
            if (executing() && drawDefault) fresh = true;
        } finally {
            writingOpaque = false;
            if (current()) applyMasks(window);
        }
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GLCapabilities caps = GL.getICD();
        if (!executing()) {
            JNI.callV(red, green, blue, alpha, caps.glColorMask);
            return;
        }
        masks[0] = (byte) bits(red, green, blue, alpha);
        uniform = true;
        JNI.callV(red, green, blue, drawDefault ? writingOpaque : alpha, caps.glColorMask);
    }

    public static void glColorMaski(int buf, boolean red, boolean green, boolean blue, boolean alpha) {
        GLCapabilities caps = GL.getICD();
        long function = caps.glColorMaski;
        if (CHECKS) check(function);
        if (!executing() || buf < 0 || buf >= masks.length) {
            JNI.callV(buf, red, green, blue, alpha, function);
            return;
        }
        byte next = (byte) bits(red, green, blue, alpha);
        if (uniform && next != masks[0] && masks.length > 1) {
            Arrays.fill(masks, masks[0]);
            uniform = false;
        }
        masks[buf] = next;
        if (drawDefault) {
            if (buf == 0) JNI.callV(red, green, blue, writingOpaque, caps.glColorMask);
        } else {
            JNI.callV(buf, red, green, blue, alpha, function);
        }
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
        plainMask(caps, masks[0] | ALPHA);
        JNI.callV(clearRed, clearGreen, clearBlue, 1f, caps.glClearColor);
        JNI.callV(buffers, caps.glClear);
        JNI.callV(clearRed, clearGreen, clearBlue, clearAlpha, caps.glClearColor);
        plainMask(caps, writingOpaque ? (masks[0] | ALPHA) : (masks[0] & ~ALPHA));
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
            entry = SAVED_COLOR | (drawDefault ? DEFAULT : 0) | (uniform ? UNIFORM : 0);
            int maskBase = depth * masks.length;
            if (uniform) {
                savedMasks[maskBase] = masks[0];
            } else {
                System.arraycopy(masks, 0, savedMasks, maskBase, masks.length);
            }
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
            uniform = (entry & UNIFORM) != 0;
            int maskBase = depth * masks.length;
            if (uniform) {
                masks[0] = savedMasks[maskBase];
            } else {
                System.arraycopy(savedMasks, maskBase, masks, 0, masks.length);
            }
            int base = depth * 4;
            clearRed = savedClear[base];
            clearGreen = savedClear[base + 1];
            clearBlue = savedClear[base + 2];
            clearAlpha = savedClear[base + 3];
            if (((entry & DEFAULT) != 0) != drawDefault && (alpha() || !uniform)) applyMasks(window);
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
        if (listDefault != drawDefault && (alpha() || !uniform)) applyMasks(window);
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
        if (target == GL_COLOR_WRITEMASK && current() && index >= 0 && index < masks.length) {
            if (index == 0 || (drawDefault && uniform)) {
                memPutByte(data + 3, (byte) (alpha() ? 1 : 0));
            } else if (drawDefault) {
                int bits = masks[index];
                memPutByte(data, (byte) ((bits & RED) != 0 ? 1 : 0));
                memPutByte(data + 1, (byte) ((bits & GREEN) != 0 ? 1 : 0));
                memPutByte(data + 2, (byte) ((bits & BLUE) != 0 ? 1 : 0));
                memPutByte(data + 3, (byte) ((bits & ALPHA) != 0 ? 1 : 0));
            }
        }
    }

    public static void nglGetIntegeri_v(int target, int index, long data) {
        long function = GL.getICD().glGetIntegeri_v;
        if (CHECKS) check(function);
        JNI.callPV(target, index, data, function);
        if (target == GL_COLOR_WRITEMASK && current() && index >= 0 && index < masks.length) {
            if (index == 0 || (drawDefault && uniform)) {
                memPutInt(data + 12, alpha() ? 1 : 0);
            } else if (drawDefault) {
                int bits = masks[index];
                memPutInt(data, (bits & RED) != 0 ? 1 : 0);
                memPutInt(data + 4, (bits & GREEN) != 0 ? 1 : 0);
                memPutInt(data + 8, (bits & BLUE) != 0 ? 1 : 0);
                memPutInt(data + 12, (bits & ALPHA) != 0 ? 1 : 0);
            }
        }
    }

    public static void glGetIntegeri_v(int target, int index, int[] data) {
        long function = GL.getICD().glGetIntegeri_v;
        if (CHECKS) {
            check(function);
            check(data, 1);
        }
        JNI.callPV(target, index, data, function);
        if (target == GL_COLOR_WRITEMASK && data.length > 3 && current() && index >= 0 && index < masks.length) {
            if (index == 0 || (drawDefault && uniform)) {
                data[3] = alpha() ? 1 : 0;
            } else if (drawDefault) {
                int bits = masks[index];
                data[0] = (bits & RED) != 0 ? 1 : 0;
                data[1] = (bits & GREEN) != 0 ? 1 : 0;
                data[2] = (bits & BLUE) != 0 ? 1 : 0;
                data[3] = (bits & ALPHA) != 0 ? 1 : 0;
            }
        }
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
        if (drawDefault != wasDefault && (alpha() || !uniform) && !compiling) applyMasks(window);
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
        plainMask(caps, ALPHA);
        JNI.callV(clearRed, clearGreen, clearBlue, 1f, caps.glClearColor);
        JNI.callV(GL_COLOR_BUFFER_BIT, caps.glClear);
        JNI.callV(clearRed, clearGreen, clearBlue, clearAlpha, caps.glClearColor);
        if (push) JNI.callV(caps.glPopAttrib);
        if (!drawDefault) bindDraw(caps, drawFramebuffer);
        applyMasks(caps);
    }

    private static void bindDraw(GLCapabilities caps, int framebuffer) {
        if (drawExt) {
            JNI.callV(caps.GL_EXT_framebuffer_blit ? GL_DRAW_FRAMEBUFFER : GL_FRAMEBUFFER, framebuffer, caps.glBindFramebufferEXT);
        } else {
            JNI.callV(GL_DRAW_FRAMEBUFFER, framebuffer, caps.glBindFramebuffer);
        }
    }

    // Older Windows AMD drivers mishandle glColorMaski on the default framebuffer
    private static void applyMasks(GLCapabilities caps) {
        if (drawDefault) {
            plainMask(caps, writingOpaque ? (masks[0] | ALPHA) : (masks[0] & ~ALPHA));
            return;
        }
        byte base = masks[0];
        plainMask(caps, base);
        if (!uniform) {
            for (int i = 1; i < masks.length; i++) {
                if (masks[i] != base) indexedMask(caps, i, masks[i]);
            }
        }
    }

    private static void plainMask(GLCapabilities caps, int bits) {
        JNI.callV((bits & RED) != 0, (bits & GREEN) != 0, (bits & BLUE) != 0, (bits & ALPHA) != 0, caps.glColorMask);
    }

    private static void indexedMask(GLCapabilities caps, int buf, int bits) {
        JNI.callV(buf, (bits & RED) != 0, (bits & GREEN) != 0, (bits & BLUE) != 0, (bits & ALPHA) != 0, caps.glColorMaski);
    }

    private static boolean alpha() {
        return (masks[0] & ALPHA) != 0;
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
