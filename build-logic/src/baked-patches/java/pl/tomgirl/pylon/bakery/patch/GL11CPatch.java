package pl.tomgirl.pylon.bakery.patch;

import org.lwjgl.opengl.WindowAlpha;

@SuppressWarnings("unused")
public abstract class GL11CPatch {
    @Replace
    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        WindowAlpha.glColorMask(red, green, blue, alpha);
    }

    @Replace
    public static void glClearColor(float red, float green, float blue, float alpha) {
        WindowAlpha.glClearColor(red, green, blue, alpha);
    }

    @Replace
    public static void glClear(int mask) {
        WindowAlpha.glClear(mask);
    }

    @Replace
    public static void nglGetBooleanv(int pname, long params) {
        WindowAlpha.nglGetBooleanv(pname, params);
    }

    @Replace
    public static void nglGetIntegerv(int pname, long params) {
        WindowAlpha.nglGetIntegerv(pname, params);
    }

    @Replace
    public static void nglGetFloatv(int pname, long params) {
        WindowAlpha.nglGetFloatv(pname, params);
    }

    @Replace
    public static void nglGetDoublev(int pname, long params) {
        WindowAlpha.nglGetDoublev(pname, params);
    }

    @Replace
    public static void glGetIntegerv(int pname, int[] params) {
        WindowAlpha.glGetIntegerv(pname, params);
    }

    @Replace
    public static void glGetFloatv(int pname, float[] params) {
        WindowAlpha.glGetFloatv(pname, params);
    }

    @Replace
    public static void glGetDoublev(int pname, double[] params) {
        WindowAlpha.glGetDoublev(pname, params);
    }
}
