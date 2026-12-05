package pl.tomgirl.pylon.bakery.patch;

import org.lwjgl.opengl.WindowAlpha;

@SuppressWarnings("unused")
public abstract class GL30CPatch {
    @Replace
    public static void glBindFramebuffer(int target, int framebuffer) {
        WindowAlpha.glBindFramebuffer(target, framebuffer);
    }

    @Replace
    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        WindowAlpha.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    @Replace
    public static void glColorMaski(int buf, boolean red, boolean green, boolean blue, boolean alpha) {
        WindowAlpha.glColorMaski(buf, red, green, blue, alpha);
    }

    @Replace
    public static void nglGetBooleani_v(int target, int index, long data) {
        WindowAlpha.nglGetBooleani_v(target, index, data);
    }

    @Replace
    public static void nglGetIntegeri_v(int target, int index, long data) {
        WindowAlpha.nglGetIntegeri_v(target, index, data);
    }

    @Replace
    public static void glGetIntegeri_v(int target, int index, int[] data) {
        WindowAlpha.glGetIntegeri_v(target, index, data);
    }
}
