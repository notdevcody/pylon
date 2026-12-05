package pl.tomgirl.pylon.bakery.patch;

import org.lwjgl.opengl.WindowAlpha;

@SuppressWarnings("unused")
public abstract class GL45CPatch {
    @Replace
    public static void glBlitNamedFramebuffer(int readFramebuffer, int drawFramebuffer, int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        WindowAlpha.glBlitNamedFramebuffer(readFramebuffer, drawFramebuffer, srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }
}
