package com.MechGaming.NoSoloPlay.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

public final class WaitingTransformer implements IClassTransformer, Opcodes {
    private static final String HOOKS = "com/MechGaming/NoSoloPlay/WaitingHooks";
    private static final String ENTITY = "(Lnet/minecraft/entity/Entity;)Z";
    private static final String DAMAGE = "(Lnet/minecraft/util/DamageSource;F)Z";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || transformedName == null) {
            return bytes;
        }
        int expected;
        switch (transformedName) {
            case "net.minecraft.entity.player.EntityPlayerMP": expected = 3; break;
            case "net.minecraft.entity.Entity": expected = 2; break;
            case "net.minecraft.entity.EntityLivingBase": expected = 1; break;
            case "net.minecraft.network.NetHandlerPlayServer": expected = 2; break;
            case "net.minecraft.client.entity.EntityPlayerSP": expected = 1; break;
            default: return bytes;
        }

        ClassNode node = new ClassNode(ASM5);
        new ClassReader(bytes).accept(node, 0);
        int patched = 0;
        int packetChecks = 0;
        for (MethodNode method : node.methods) {
            switch (transformedName) {
                case "net.minecraft.entity.player.EntityPlayerMP":
                    if (matches(method, "onUpdate", "func_70071_h_", "()V")
                            || matches(method, "onUpdateEntity", "func_71127_g", "()V")
                            || matches(method, "attackEntityFrom", "func_70097_a", DAMAGE)) {
                        addEntityGuard(method, method.desc.equals(DAMAGE));
                        patched++;
                    }
                    break;
                case "net.minecraft.entity.Entity":
                    if (matches(method, "move", "func_70091_d", "(Lnet/minecraft/entity/MoverType;DDD)V")
                            || matches(method, "setFire", "func_70015_d", "(I)V")) {
                        addEntityGuard(method, false);
                        patched++;
                    }
                    break;
                case "net.minecraft.entity.EntityLivingBase":
                    if (matches(method, "setHealth", "func_70606_j", "(F)V")) {
                        addEntityGuard(method, false);
                        patched++;
                    }
                    break;
                case "net.minecraft.client.entity.EntityPlayerSP":
                    if (matches(method, "onUpdate", "func_70071_h_", "()V")) {
                        InsnList guard = new InsnList();
                        guard.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "clientFrozen", "()Z", false));
                        finishGuard(guard, false);
                        method.instructions.insert(guard);
                        patched++;
                    }
                    break;
                case "net.minecraft.network.NetHandlerPlayServer":
                    if (matches(method, "setPlayerLocation", "func_175089_a", "(DDDFFLjava/util/Set;)V")) {
                        InsnList guard = new InsnList();
                        guard.add(new VarInsnNode(ALOAD, 0));
                        guard.add(new FieldInsnNode(GETFIELD, node.name,
                            method.name.equals("setPlayerLocation") ? "player" : "field_147369_b",
                            "Lnet/minecraft/entity/player/EntityPlayerMP;"));
                        guard.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "frozen", ENTITY, false));
                        finishGuard(guard, false);
                        method.instructions.insert(guard);
                        patched++;
                    } else if (addPacketCheck(method)) {
                        packetChecks++;
                    }
                    break;
                default:
                    throw new IllegalStateException(transformedName);
            }
        }
        if (transformedName.equals("net.minecraft.network.NetHandlerPlayServer")) {
            // Require the packet guards in addition to the teleport guard.
            if (packetChecks >= 20) {
                patched++;
            }
        }
        if (patched != expected) {
            throw new IllegalStateException("NoSoloPlay could not install waiting safeguards in " + transformedName
                + " (installed " + patched + "/" + expected + ", play packet checks " + packetChecks + ")");
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean matches(MethodNode method, String mcp, String srg, String descriptor) {
        return (mcp.equals(method.name) || srg.equals(method.name)) && descriptor.equals(method.desc);
    }

    private static void addEntityGuard(MethodNode method, boolean returnsBoolean) {
        InsnList guard = new InsnList();
        guard.add(new VarInsnNode(ALOAD, 0));
        guard.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "frozen", ENTITY, false));
        finishGuard(guard, returnsBoolean);
        method.instructions.insert(guard);
    }

    private static boolean addPacketCheck(MethodNode method) {
        Type[] arguments = Type.getArgumentTypes(method.desc);
        if ((method.access & (ACC_PUBLIC | ACC_STATIC)) != ACC_PUBLIC || arguments.length != 1
                || !arguments[0].getDescriptor().startsWith("Lnet/minecraft/network/play/client/CPacket")
                || !Type.VOID_TYPE.equals(Type.getReturnType(method.desc))) {
            return false;
        }
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode)) {
                continue;
            }
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.owner.equals("net/minecraft/network/PacketThreadUtil")
                    && (call.name.equals("checkThreadAndEnqueue") || call.name.equals("func_180031_a"))) {
                InsnList guard = new InsnList();
                guard.add(new VarInsnNode(ALOAD, 0));
                guard.add(new VarInsnNode(ALOAD, 1));
                guard.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "rejectPacket",
                    "(Lnet/minecraft/network/NetHandlerPlayServer;Lnet/minecraft/network/Packet;)Z", false));
                finishGuard(guard, false);
                method.instructions.insert(insn, guard);
                return true;
            }
        }
        return false;
    }

    private static void finishGuard(InsnList guard, boolean returnsBoolean) {
        LabelNode proceed = new LabelNode();
        guard.add(new JumpInsnNode(IFEQ, proceed));
        if (returnsBoolean) {
            guard.add(new InsnNode(ICONST_0));
        }
        guard.add(new InsnNode(returnsBoolean ? IRETURN : RETURN));
        guard.add(proceed);
        guard.add(new FrameNode(F_SAME, 0, null, 0, null));
    }
}
