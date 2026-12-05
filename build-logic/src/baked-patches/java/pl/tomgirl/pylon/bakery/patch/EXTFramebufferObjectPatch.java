package pl.tomgirl.pylon.bakery.patch;

import org.lwjgl.opengl.WindowAlpha;

@SuppressWarnings("unused")
public abstract class EXTFramebufferObjectPatch {
    @Replace
    public static void glBindFramebufferEXT(int target, int framebuffer) {
        WindowAlpha.glBindFramebufferEXT(target, framebuffer);
    }
}
