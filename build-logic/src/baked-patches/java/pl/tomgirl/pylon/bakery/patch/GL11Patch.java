package pl.tomgirl.pylon.bakery.patch;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.WindowAlpha;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL11.*;

@SuppressWarnings("unused")
public abstract class GL11Patch {
    private static boolean pylon$assertContext() {
        try {
            GL.getCapabilities();
            return false;
        } catch (IllegalStateException e) {
            Logger.getLogger("Pylon").log(Level.SEVERE, "glGetString called without a GL context", e);
            return true;
        }
    }

    @Replace
    public static void glPushAttrib(int mask) {
        WindowAlpha.glPushAttrib(mask);
    }

    @Replace
    public static void glPopAttrib() {
        WindowAlpha.glPopAttrib();
    }

    @Replace
    public static void glNewList(int n, int mode) {
        WindowAlpha.glNewList(n, mode);
    }

    @Replace
    public static void glEndList() {
        WindowAlpha.glEndList();
    }

    @CompatStub
    private static void glDrawElements(int mode, int count, int type, ByteBuffer indices) {
        GL11.nglDrawElements(mode, count, type, MemoryUtil.memAddress(indices));
    }

    @CompatStub
    private static void glTexCoordPointer(int i, int stride, FloatBuffer pointer) {
        GL11.glTexCoordPointer(i, GL_FLOAT, stride, pointer);
    }

    @CompatStub
    private static void glTexCoordPointer(int i, int stride, ShortBuffer pointer) {
        GL11.glTexCoordPointer(i, GL_SHORT, stride, pointer);
    }

    @CompatStub
    private static void glColorPointer(int i, boolean bl, int i2, ByteBuffer pointer) {
        GL11.glColorPointer(i, GL_UNSIGNED_BYTE, i2, pointer);
    }
    
    @CompatStub
    private static void glColorPointer(int size, int stride, FloatBuffer pointer) {
        GL11.glColorPointer(size, GL11.GL_FLOAT, stride, pointer);
    }

    @CompatStub
    private static void glVertexPointer(int i, int i2, FloatBuffer pointer) {
        GL11.glVertexPointer(i, GL_FLOAT, i2, pointer);
    }

    @CompatStub
    private static void glNormalPointer(int stride, ByteBuffer pointer) {
        GL11.glNormalPointer(GL_BYTE, stride, pointer);
    }

    @CompatStub
    private static void glNormalPointer(int stride, FloatBuffer pointer) {
        GL11.glNormalPointer(GL_FLOAT, stride, pointer);
    }

    @CompatStub("glGetBooleanv") private static void glGetBoolean(int pname, ByteBuffer params) {}
    @CompatStub("glGetFloatv") private static void glGetFloat(int pname, FloatBuffer params) {}
    @CompatStub("glGetIntegerv") private static void glGetInteger(int pname, IntBuffer params) {}
    @CompatStub("glFogfv") private static void glFog(int pname, FloatBuffer params) {}
    @CompatStub("glLightfv") private static void glLight(int light, int pname, FloatBuffer params) {}
    @CompatStub("glLightModelfv") private static void glLightModel(int pname, FloatBuffer params) {}
    @CompatStub("glMultMatrixf") private static void glMultMatrix(FloatBuffer matrix) {}
    @CompatStub("glTexEnvfv") private static void glTexEnv(int target, int pname, FloatBuffer params) {}
    @CompatStub("glTexGenfv") private static void glTexGen(int coord, int pname, FloatBuffer params) {}
    @CompatStub("glLoadMatrixf") private static void glLoadMatrix(FloatBuffer matrix) {}
}
