package pl.tomgirl.pylon.bakery.patch;

import org.lwjgl.opengl.WindowAlpha;

@SuppressWarnings("unused")
public abstract class GL43CPatch {
    @Replace
    public static void nglInvalidateFramebuffer(int target, int numAttachments, long attachments) {
        WindowAlpha.nglInvalidateFramebuffer(target, numAttachments, attachments);
    }

    @Replace
    public static void glInvalidateFramebuffer(int target, int[] attachments) {
        WindowAlpha.glInvalidateFramebuffer(target, attachments);
    }

    @Replace
    public static void nglInvalidateSubFramebuffer(int target, int numAttachments, long attachments, int x, int y, int width, int height) {
        WindowAlpha.nglInvalidateSubFramebuffer(target, numAttachments, attachments, x, y, width, height);
    }

    @Replace
    public static void glInvalidateSubFramebuffer(int target, int[] attachments, int x, int y, int width, int height) {
        WindowAlpha.glInvalidateSubFramebuffer(target, attachments, x, y, width, height);
    }
}
