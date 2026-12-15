package io.github.phelllo.botmanager.net;

import io.github.phelllo.botmanager.BotManagerMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** The two packets the mod uses: a GUI action going up, a state snapshot coming down. */
public final class BotNet {
    public record Action(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(Identifier.fromNamespaceAndPath(BotManagerMod.ID, "action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.TRUSTED_COMPOUND_TAG, Action::data, Action::new);
        @Override public Type<Action> type() { return TYPE; }
    }

    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Identifier.fromNamespaceAndPath(BotManagerMod.ID, "state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.TRUSTED_COMPOUND_TAG, State::data, State::new);
        @Override public Type<State> type() { return TYPE; }
    }
}
