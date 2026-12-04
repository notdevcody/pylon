package pl.tomgirl.pylon.game.patch;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public abstract class InsnTracker extends MethodVisitor {
    private static final int OTHER = -1;
    private final int[] recent = {OTHER, OTHER, OTHER, OTHER};

    protected InsnTracker(MethodVisitor next) { super(Opcodes.ASM9, next); }

    public static int push(int opcode, int operand) { return opcode << 16 | (operand & 0xFFFF); }

    protected boolean lastWere(int... expected) {
        for (int i = 0; i < expected.length; i++) {
            if (recent[recent.length - expected.length + i] != expected[i]) return false;
        }
        return true;
    }

    private void record(int insn) {
        System.arraycopy(recent, 1, recent, 0, recent.length - 1);
        recent[recent.length - 1] = insn;
    }

    @Override
    public void visitInsn(int opcode) { record(opcode); super.visitInsn(opcode); }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        record(opcode == Opcodes.NEWARRAY ? OTHER : push(opcode, operand));
        super.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitVarInsn(int opcode, int index) { record(OTHER); super.visitVarInsn(opcode, index); }

    @Override
    public void visitTypeInsn(int opcode, String type) { record(OTHER); super.visitTypeInsn(opcode, type); }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
        record(OTHER);
        super.visitFieldInsn(opcode, owner, name, descriptor);
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
        record(OTHER);
        super.visitMethodInsn(opcode, owner, name, descriptor, itf);
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap, Object... arguments) {
        record(OTHER);
        super.visitInvokeDynamicInsn(name, descriptor, bootstrap, arguments);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) { record(OTHER); super.visitJumpInsn(opcode, label); }

    @Override
    public void visitLabel(Label label) { record(OTHER); super.visitLabel(label); }

    @Override
    public void visitLdcInsn(Object value) { record(OTHER); super.visitLdcInsn(value); }

    @Override
    public void visitIincInsn(int index, int increment) { record(OTHER); super.visitIincInsn(index, increment); }

    @Override
    public void visitTableSwitchInsn(int min, int max, Label fallback, Label... labels) {
        record(OTHER);
        super.visitTableSwitchInsn(min, max, fallback, labels);
    }

    @Override
    public void visitLookupSwitchInsn(Label fallback, int[] keys, Label[] labels) {
        record(OTHER);
        super.visitLookupSwitchInsn(fallback, keys, labels);
    }

    @Override
    public void visitMultiANewArrayInsn(String descriptor, int dimensions) {
        record(OTHER);
        super.visitMultiANewArrayInsn(descriptor, dimensions);
    }
}
