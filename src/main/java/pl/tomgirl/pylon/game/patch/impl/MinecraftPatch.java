package pl.tomgirl.pylon.game.patch.impl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import pl.tomgirl.pylon.game.GameHooks;
import pl.tomgirl.pylon.game.patch.Patch;

public final class MinecraftPatch extends Patch {
    private static final String DISPLAY = "org/lwjgl/opengl/Display";
    private static final int FRAME_CLEAR_MASK = 0x4100;
    private final List<Method> screenCandidates = new ArrayList<>();
    private final List<String> screenFields = new ArrayList<>();
    private String owner;
    private Method openScreen;
    private String screenField;
    private Method resizeGuard;
    private int resizeGuardIndex;
    private boolean displayCreate;
    private boolean displayTitle;
    private Method frameClear;
    private int frameClears;

    public MinecraftPatch(ClassVisitor next) { super(next); }

    @Override
    public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
        owner = name;
        super.visit(version, access, name, signature, parent, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
        MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
        Type[] arguments = Type.getArgumentTypes(descriptor);
        boolean candidate = (access & Opcodes.ACC_STATIC) == 0
            && Type.getReturnType(descriptor).equals(Type.VOID_TYPE)
            && arguments.length == 1 && arguments[0].getSort() == Type.OBJECT;

        return new ClearTracker(next) {
            private final Set<String> reads = new HashSet<>();
            private final Set<String> writes = new HashSet<>();
            private int booleanReads;
            private int lastBooleanRead = -1;

            @Override
            public void visitFieldInsn(int opcode, String fieldOwner, String field, String fieldDescriptor) {
                if (candidate && fieldOwner.equals(owner) && fieldDescriptor.equals(arguments[0].getDescriptor())) {
                    if (opcode == Opcodes.GETFIELD) reads.add(field);
                    if (opcode == Opcodes.PUTFIELD) writes.add(field);
                }
                lastBooleanRead = isBooleanRead(opcode, fieldOwner, fieldDescriptor) ? booleanReads++ : -1;
                super.visitFieldInsn(opcode, fieldOwner, field, fieldDescriptor);
            }

            @Override
            public void visitMethodInsn(int opcode, String calledOwner, String called, String calledDescriptor, boolean itf) {
                if (isFrameClear(opcode, calledDescriptor)) {
                    frameClear = new Method(name, descriptor);
                    frameClears++;
                }
                if (calledOwner.equals(DISPLAY)) {
                    displayCreate |= called.equals("create") && calledDescriptor.endsWith(")V");
                    displayTitle |= called.equals("setTitle") && calledDescriptor.equals("(Ljava/lang/String;)V");
                    if (called.equals("wasResized") && lastBooleanRead >= 0) {
                        resizeGuard = new Method(name, descriptor);
                        resizeGuardIndex = lastBooleanRead;
                    }
                }
                lastBooleanRead = -1;
                super.visitMethodInsn(opcode, calledOwner, called, calledDescriptor, itf);
            }

            @Override
            public void visitEnd() {
                writes.stream().filter(reads::contains).findFirst().ifPresent(field -> {
                    screenCandidates.add(new Method(name, descriptor));
                    screenFields.add(field);
                });
                super.visitEnd();
            }
        };
    }

    @Override
    public boolean matches() {
        if (!displayCreate || !displayTitle) {
            return false;
        }

        if (screenCandidates.size() == 1) {
            openScreen = screenCandidates.get(0);
            screenField = screenFields.get(0);
        }

        return true;
    }

    @Override
    public void applied() {
        if (openScreen != null) {
            GameHooks.screenPatchAvailable = true;
        }
        if (frameClears == 1) {
            GameHooks.frameClearPatched = true;
        }
    }

    @Override
    public ClassVisitor apply(ClassVisitor writer) {
        return new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                boolean patchesScreen = new Method(name, descriptor).equals(openScreen);
                boolean patchesResize = new Method(name, descriptor).equals(resizeGuard);
                boolean patchesClear = frameClears == 1 && new Method(name, descriptor).equals(frameClear);
                return new ClearTracker(method) {
                    private int booleanReads;

                    @Override
                    public void visitFieldInsn(int opcode, String fieldOwner, String field, String fieldDescriptor) {
                        if (patchesResize && isBooleanRead(opcode, fieldOwner, fieldDescriptor) && booleanReads++ == resizeGuardIndex) {
                            super.visitInsn(Opcodes.POP);
                            super.visitInsn(Opcodes.ICONST_0);
                            return;
                        }
                        if (patchesScreen && opcode == Opcodes.PUTFIELD && fieldOwner.equals(owner) && field.equals(screenField)) {
                            super.visitInsn(Opcodes.DUP_X1);
                            super.visitFieldInsn(opcode, fieldOwner, field, fieldDescriptor);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, "screenOpened", "(Ljava/lang/Object;)V", false);
                            return;
                        }
                        super.visitFieldInsn(opcode, fieldOwner, field, fieldDescriptor);
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String calledOwner, String called, String calledDescriptor, boolean itf) {
                        if (patchesClear && isFrameClear(opcode, calledDescriptor)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, "beginFrameClear", "()V", false);
                            super.visitMethodInsn(opcode, calledOwner, called, calledDescriptor, itf);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, "endFrameClear", "()V", false);
                            return;
                        }
                        if (calledOwner.equals(DISPLAY) && called.equals("create") && calledDescriptor.endsWith(")V")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, "setIcon", "()V", false);
                        }
                        super.visitMethodInsn(opcode, calledOwner, called, calledDescriptor, itf);
                    }

                    @Override
                    public void visitMaxs(int maxStack, int maxLocals) {
                        super.visitMaxs(Math.max(maxStack, 1) + (patchesScreen ? 1 : 0), maxLocals);
                    }
                };
            }
        };
    }

    private abstract static class ClearTracker extends MethodVisitor {
        private boolean clearMaskPushed;

        ClearTracker(MethodVisitor next) { super(Opcodes.ASM9, next); }

        boolean isFrameClear(int opcode, String calledDescriptor) {
            boolean clear = clearMaskPushed && opcode == Opcodes.INVOKESTATIC && calledDescriptor.equals("(I)V");
            clearMaskPushed = false;
            return clear;
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            clearMaskPushed = opcode == Opcodes.SIPUSH && operand == FRAME_CLEAR_MASK;
            super.visitIntInsn(opcode, operand);
        }

        @Override
        public void visitInsn(int opcode) { clearMaskPushed = false; super.visitInsn(opcode); }

        @Override
        public void visitVarInsn(int opcode, int index) { clearMaskPushed = false; super.visitVarInsn(opcode, index); }

        @Override
        public void visitTypeInsn(int opcode, String type) { clearMaskPushed = false; super.visitTypeInsn(opcode, type); }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            clearMaskPushed = false;
            super.visitFieldInsn(opcode, owner, name, descriptor);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
            clearMaskPushed = false;
            super.visitMethodInsn(opcode, owner, name, descriptor, itf);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap, Object... arguments) {
            clearMaskPushed = false;
            super.visitInvokeDynamicInsn(name, descriptor, bootstrap, arguments);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) { clearMaskPushed = false; super.visitJumpInsn(opcode, label); }

        @Override
        public void visitLabel(Label label) { clearMaskPushed = false; super.visitLabel(label); }

        @Override
        public void visitLdcInsn(Object value) { clearMaskPushed = false; super.visitLdcInsn(value); }

        @Override
        public void visitIincInsn(int index, int increment) { clearMaskPushed = false; super.visitIincInsn(index, increment); }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label fallback, Label... labels) {
            clearMaskPushed = false;
            super.visitTableSwitchInsn(min, max, fallback, labels);
        }

        @Override
        public void visitLookupSwitchInsn(Label fallback, int[] keys, Label[] labels) {
            clearMaskPushed = false;
            super.visitLookupSwitchInsn(fallback, keys, labels);
        }

        @Override
        public void visitMultiANewArrayInsn(String descriptor, int dimensions) {
            clearMaskPushed = false;
            super.visitMultiANewArrayInsn(descriptor, dimensions);
        }
    }

    private boolean isBooleanRead(int opcode, String fieldOwner, String fieldDescriptor) {
        return opcode == Opcodes.GETFIELD && fieldOwner.equals(owner) && fieldDescriptor.equals("Z");
    }
}
