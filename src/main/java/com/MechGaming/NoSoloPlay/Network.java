package com.MechGaming.NoSoloPlay;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.NetHandlerPlayServer;
import com.MechGaming.NoSoloPlay.server.ServerController;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

public final class Network {
    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(NoSoloPlay.ID);
    public static final byte OPEN = 0, WAIT = 1, SOLO = 2;

    private Network() {}

    public static void register() {
        CHANNEL.registerMessage(Network::handleStatus, Status.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(Network::handleSoloRequest, SoloRequest.class, 1, Side.SERVER);
    }

    private static IMessage handleStatus(Status status, MessageContext context) {
        NoSoloPlay.proxy.receive(status);
        return null;
    }

    private static IMessage handleSoloRequest(SoloRequest request, MessageContext context) {
        NetHandlerPlayServer connection = context.getServerHandler();
        connection.player.getServer().addScheduledTask(() -> ServerController.requestSolo(connection));
        return null;
    }

    public static final class SoloRequest implements IMessage {
        @Override public void fromBytes(ByteBuf buf) {}
        @Override public void toBytes(ByteBuf buf) {}
    }

    public static final class Status implements IMessage {
        public byte mode;
        public int connected, required;
        public long remainingMillis, allowanceMillis;
        public boolean soloEnabled, countdown, storageUnavailable;

        public Status() {}

        public Status(byte mode, int connected, Settings settings, long remainingMillis, boolean storageUnavailable) {
            this.mode = mode;
            this.connected = connected;
            required = settings.minimumPlayers;
            this.remainingMillis = remainingMillis;
            soloEnabled = settings.offersSoloPlay();
            countdown = settings.showSoloCountdown;
            allowanceMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(settings.getAllowanceNanos());
            this.storageUnavailable = storageUnavailable;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            mode = buf.readByte();
            connected = buf.readInt();
            required = buf.readInt();
            remainingMillis = buf.readLong();
            soloEnabled = buf.readBoolean();
            countdown = buf.readBoolean();
            buf.readBoolean(); // Former animation flag, retained in the packet layout.
            storageUnavailable = buf.readBoolean();
            allowanceMillis = buf.readableBytes() >= Long.BYTES ? buf.readLong() : 0;
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeByte(mode).writeInt(connected).writeInt(required).writeLong(remainingMillis)
                .writeBoolean(soloEnabled).writeBoolean(countdown).writeBoolean(false).writeBoolean(storageUnavailable).writeLong(allowanceMillis);
        }
    }
}
