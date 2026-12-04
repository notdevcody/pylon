package pl.tomgirl.pylon.game.patch.impl;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import pl.tomgirl.pylon.game.GameHooks;
import pl.tomgirl.pylon.game.patch.InsnTracker;
import pl.tomgirl.pylon.game.patch.Patch;

public final class FramebufferPatch extends Patch {
    private boolean framebuffer;
    private boolean matches;

    public FramebufferPatch(ClassVisitor next) { super(next); }

    @Override
    public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
        framebuffer = name.equals(GameHooks.framebufferClass);
        matches = false;
        super.visit(version, access, name, signature, parent, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
        MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
        return framebuffer ? new MaskTracker(next, () -> matches = true) : next;
    }

    @Override
    public boolean matches() {
        return matches;
    }

    @Override
    public ClassVisitor apply(ClassVisitor writer) {
        return new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return new MaskTracker(method, () -> method.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, "framebufferBlit", "()V", false));
            }
        };
    }

    private static final class MaskTracker extends InsnTracker {
        private final Runnable onAlphaMask;

        MaskTracker(MethodVisitor next, Runnable onAlphaMask) {
            super(next);
            this.onAlphaMask = onAlphaMask;
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
            if (opcode == Opcodes.INVOKESTATIC && descriptor.equals("(ZZZZ)V")
                && lastWere(Opcodes.ICONST_1, Opcodes.ICONST_1, Opcodes.ICONST_1, Opcodes.ICONST_0)) {
                onAlphaMask.run();
            }
            super.visitMethodInsn(opcode, owner, name, descriptor, itf);
        }
    }
}
