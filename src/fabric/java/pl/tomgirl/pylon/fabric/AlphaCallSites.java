package pl.tomgirl.pylon.fabric;

import org.objectweb.asm.*;

final class AlphaCallSites {
    private static final String GL = "org/lwjgl/opengl/";
    private static final String ALPHA = "pl/tomgirl/pylon/window/DirectWindowAlpha";

    private AlphaCallSites() {}

    static byte[] transform(String name, byte[] bytes) {
        if (bytes == null || name == null || name.startsWith("org.lwjgl.") || name.startsWith("org/lwjgl/")
            || name.startsWith("pl.tomgirl.pylon.") || name.startsWith("pl/tomgirl/pylon/")
           ) return bytes;
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        boolean[] changed = {false};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] exceptions) {
                MethodVisitor original = super.visitMethod(access, method, desc, signature, exceptions);
                return new MethodVisitor(Opcodes.ASM9, original) {
                    @Override
                    public void visitMaxs(int stack, int locals) {
                        super.visitMaxs(stack + 1, locals);
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String desc, boolean itf) {
                        if (opcode == Opcodes.INVOKESTATIC && owner.startsWith(GL)) {
                            String replacement = replacement(owner.substring(GL.length()), method, desc);
                            if (replacement != null) {
                                super.visitMethodInsn(opcode, ALPHA, replacement, desc, false);
                                changed[0] = true;
                                return;
                            }
                            if (method.startsWith("glBlitFramebuffer") || method.startsWith("glDrawBuffer")
                                || method.equals("glColorMaski") || method.equals("glColorMaskIndexedEXT")
                                || method.equals("glBindFramebufferOES") || method.equals("glBlendFunci")
                                || method.equals("glBlendFuncSeparatei") || method.equals("glBlendFuncSeparateEXT")
                                || method.equals("glBlendFuncIndexedAMD") || method.equals("glBlendFuncSeparateIndexedAMD")) {
                                super.visitLdcInsn(owner + "." + method);
                                super.visitMethodInsn(opcode, ALPHA, "invalidateWindow", "(Ljava/lang/String;)V", false);
                                changed[0] = true;
                            }
                        }
                        super.visitMethodInsn(opcode, owner, method, desc, itf);
                    }
                };
            }
        }, 0);
        return changed[0] ? writer.toByteArray() : bytes;
    }

    private static String replacement(String owner, String name, String desc) {
        if (owner.equals("GL11") || owner.equals("GL11C")) {
            if (name.equals("glDrawBuffer") && desc.equals("(I)V")) return "drawBuffer";
            if (name.equals("glColorMask") && desc.equals("(ZZZZ)V")) return "colorMask";
            if (name.equals("glPushAttrib") && desc.equals("(I)V")) return "pushAttrib";
            if (name.equals("glPopAttrib") && desc.equals("()V")) return "popAttrib";
            if (name.equals("glBlendFunc") && desc.equals("(II)V")) return "blendFunc";
        }
        if (desc.equals("(II)V") && name.equals("glBindFramebuffer")
            && (owner.equals("GL30") || owner.equals("GL30C") || owner.equals("ARBFramebufferObject"))) {
            return "bindFramebuffer";
        }
        if (desc.equals("(II)V") && name.equals("glBindFramebufferEXT") && owner.equals("EXTFramebufferObject")) {
            return "bindFramebufferExt";
        }
        if (desc.equals("(IIII)V") && name.equals("glBlendFuncSeparate")
            && (owner.equals("GL14") || owner.equals("GL14C"))) {
            return "blendFuncSeparate";
        }
        return null;
    }
}
