package br.biomecompass;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class Net {
	public static final int NONE = 0, SEARCHING = 1, FOUND = 2, NOT_FOUND = 3;
	public static final int OVERWORLD = 0, NETHER = 1, END = 2;
	public static final int NO_ALERT = 0, ALERT_FOUND = 1, ALERT_ARRIVED = 2;

	/** distance = -1 quando a posição ainda não é conhecida. */
	public record Entry(String id, int dim, boolean available, boolean discovered, int distance) { }

	/** Servidor -> cliente: abre o menu. */
	public record Menu(int currentDim, List<Entry> biomes) implements CustomPacketPayload {
		public static final Type<Menu> TYPE = new Type<>(BiomeCompass.id("menu"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Menu> CODEC = StreamCodec.of((buf, menu) -> {
			buf.writeVarInt(menu.currentDim);
			buf.writeVarInt(menu.biomes.size());
			for (Entry e : menu.biomes) {
				buf.writeUtf(e.id());
				buf.writeVarInt(e.dim());
				buf.writeBoolean(e.available());
				buf.writeBoolean(e.discovered());
				buf.writeVarInt(e.distance());
			}
		}, buf -> {
			int current = buf.readVarInt();
			int size = buf.readVarInt();
			List<Entry> list = new ArrayList<>();
			for (int i = 0; i < size; i++) {
				list.add(new Entry(buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt()));
			}
			return new Menu(current, list);
		});

		@Override
		public Type<Menu> type() {
			return TYPE;
		}
	}

	/** Servidor -> cliente: estado do destino deste jogador. */
	public record State(int status, String dimension, String biome, BlockPos pos, int alert, boolean guiding)
			implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(BiomeCompass.id("state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, s) -> {
			buf.writeVarInt(s.status);
			buf.writeUtf(s.dimension);
			buf.writeUtf(s.biome);
			buf.writeBlockPos(s.pos);
			buf.writeVarInt(s.alert);
			buf.writeBoolean(s.guiding);
		}, buf -> new State(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readBlockPos(),
				buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** Cliente -> servidor: "" cancela, "*" inicia a guia, outro valor escolhe um bioma. */
	public record Select(String biome, boolean autoGuide) implements CustomPacketPayload {
		public static final Type<Select> TYPE = new Type<>(BiomeCompass.id("select"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.of((buf, s) -> {
			buf.writeUtf(s.biome);
			buf.writeBoolean(s.autoGuide);
		}, buf -> new Select(buf.readUtf(), buf.readBoolean()));

		@Override
		public Type<Select> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Menu.TYPE, Menu.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Select.TYPE, Select.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Select.TYPE, (payload, context) ->
				context.server().execute(() -> Locator.select(context.player(), payload.biome(), payload.autoGuide())));
	}
}
