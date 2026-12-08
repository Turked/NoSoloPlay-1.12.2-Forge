package com.MechGaming.NoSoloPlay.server;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import java.time.Instant;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.CPacketChatMessage;
import net.minecraft.network.play.client.CPacketClientStatus;
import net.minecraft.network.play.client.CPacketConfirmTeleport;
import net.minecraft.network.play.client.CPacketCustomPayload;
import net.minecraft.network.play.client.CPacketKeepAlive;
import net.minecraft.network.play.client.CPacketTabComplete;
import com.MechGaming.NoSoloPlay.NoSoloPlay;

final class WaitingPackets extends ChannelInboundHandlerAdapter {
    volatile boolean waiting;
    volatile Disconnect disconnect;

    @Override
    public void channelInactive(ChannelHandlerContext context) throws Exception {
        disconnect = new Disconnect(Instant.now(), System.nanoTime());
        super.channelInactive(context);
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        if (waiting && message instanceof Packet && !allowed((Packet<?>) message)) {
            if (message instanceof CPacketCustomPayload) {
                ReferenceCountUtil.release(((CPacketCustomPayload) message).getBufferData());
            } else {
                ReferenceCountUtil.release(message);
            }
            return;
        }
        super.channelRead(context, message);
    }

    static boolean allowed(Packet<?> packet) {
        if (packet instanceof CPacketKeepAlive || packet instanceof CPacketConfirmTeleport
                || packet instanceof CPacketChatMessage || packet instanceof CPacketTabComplete) {
            return true;
        }
        if (packet instanceof CPacketClientStatus) {
            return ((CPacketClientStatus) packet).getStatus() == CPacketClientStatus.State.PERFORM_RESPAWN;
        }
        if (packet instanceof CPacketCustomPayload) {
            String channel = ((CPacketCustomPayload) packet).getChannelName();
            return NoSoloPlay.ID.equals(channel) || "MC|Brand".equals(channel);
        }
        return false;
    }

    static final class Disconnect {
        final Instant wall;
        final long nanos;

        Disconnect(Instant wall, long nanos) {
            this.wall = wall;
            this.nanos = nanos;
        }
    }
}
