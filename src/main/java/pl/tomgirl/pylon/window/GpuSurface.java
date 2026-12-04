package pl.tomgirl.pylon.window;

public interface GpuSurface {
    long createWindow(String title, int width, int height, boolean resizable);
    void makeCurrent();
    void releaseCurrent();
    void swapBuffers();
    default void beginFrameClear() {}
    default void endFrameClear() {}
    default void framebufferBlit() {}
    void setVSyncEnabled(boolean enabled);
    void destroy();
}
