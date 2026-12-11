package com.MechGaming.NoSoloPlay.server;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.CPacketChatMessage;
import net.minecraft.network.play.client.CPacketClientStatus;
import net.minecraft.network.play.client.CPacketConfirmTeleport;
import net.minecraft.network.play.client.CPacketCustomPayload;
import net.minecraft.network.play.client.CPacketHeldItemChange;
import net.minecraft.network.play.client.CPacketKeepAlive;
import net.minecraft.network.play.client.CPacketPlayer;
import net.minecraft.network.play.client.CPacketTabComplete;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;

public final class WaitingPacketsTest {
    public static void main(String[] args) {
        WaitingPackets gate = new WaitingPackets();
        EmbeddedChannel channel = new EmbeddedChannel(gate);
        try {
            gate.waiting = true;
            for (String name : new String[] {"nosoloplay", "MC|Brand", "REGISTER", "UNREGISTER",
                    "example:connect", "MC|Example"}) {
                CPacketCustomPayload payload = payload(name);
                passes(channel, payload);
                expect(payload.getBufferData().refCnt() == 1, name + " buffer is still owned by downstream");
                expect(payload.getBufferData().readByte() == 7, name + " buffer is untouched");
                payload.getBufferData().release();
            }

            PacketBuffer buffer = new PacketBuffer(Unpooled.buffer().writeByte(7));
            passes(channel, new FMLProxyPacket(buffer, "example_forge"));
            expect(buffer.refCnt() == 1, "Forge proxy packet buffer is still owned by downstream");
            buffer.release();
            passes(channel, new CPacketPlayer() {});
            passes(channel, new CPacketChatMessage());
            passes(channel, new CPacketTabComplete());
            passes(channel, new CPacketKeepAlive());
            passes(channel, new CPacketConfirmTeleport());
            passes(channel, new CPacketClientStatus(CPacketClientStatus.State.PERFORM_RESPAWN));

            for (String name : new String[] {"MC|BEdit", "MC|BSign", "MC|TrSel", "MC|AdvCmd",
                    "MC|AutoCmd", "MC|Beacon", "MC|ItemName", "MC|Struct", "MC|PickItem"}) {
                CPacketCustomPayload payload = payload(name);
                expect(!channel.writeInbound(payload), name + " is blocked during waiting");
                expect(payload.getBufferData().refCnt() == 0, name + " buffer is released");
            }
            expect(!channel.writeInbound(new CPacketPlayer.Position()), "movement is blocked");
            expect(!channel.writeInbound(new CPacketHeldItemChange()), "hotbar changes are blocked");
            expect(!channel.writeInbound(new CPacketClientStatus(CPacketClientStatus.State.REQUEST_STATS)),
                "stats requests are blocked");

            gate.waiting = false;
            passes(channel, new CPacketPlayer.PositionRotation());
            CPacketCustomPayload payload = payload("MC|PickItem");
            passes(channel, payload);
            payload.getBufferData().release();
        } finally {
            channel.finishAndReleaseAll();
        }
        expect(gate.disconnect != null, "disconnect time is recorded");
        System.out.println("Vanilla waiting restrictions, mod packet forwarding, and disconnect checks passed.");
    }

    private static CPacketCustomPayload payload(String name) {
        return new CPacketCustomPayload(name, new PacketBuffer(Unpooled.buffer().writeByte(7)));
    }

    private static void passes(EmbeddedChannel channel, Object packet) {
        expect(channel.writeInbound(packet), "packet reaches downstream: " + packet.getClass());
        expect(channel.readInbound() == packet, "downstream receives the original packet");
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
