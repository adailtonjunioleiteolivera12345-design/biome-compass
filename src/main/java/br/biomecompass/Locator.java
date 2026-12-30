package br.biomecompass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.biome.Biome;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;

/** Toda a busca e o estado ficam no servidor. */
public final class Locator {
	private static final int STEP = 32;
	private static final int MAX_RING = 6400 / STEP;
	private static final long BUDGET_NANOS = 4_000_000L; // por tick, somando todos os jogadores
	private static final int[] SURFACE_Y = {64, 96, 128, 160, 200, 32, 0};
	private static final int[] CAVE_Y = {-48, -32, -16, 0, 16, 32, 48, -60, 64, 96};

	public record Target(String dimension, String biome, BlockPos pos, boolean arrived) {
		static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Target::dimension),
				Codec.STRING.fieldOf("biome").forGetter(Target::biome),
				BlockPos.CODEC.fieldOf("pos").forGetter(Target::pos),
				Codec.BOOL.fieldOf("arrived").forGetter(Target::arrived)
		).apply(i, Target::new));
	}

	private static final AttachmentType<Target> TARGET = AttachmentRegistry.create(BiomeCompass.id("target"),
			builder -> builder.persistent(Target.CODEC).copyOnDeath());

	private static final Map<UUID, Search> SEARCHES = new LinkedHashMap<>();
	private static final Map<String, BlockPos> CACHE = new HashMap<>();
	private static int ticks;

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Locator::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendSaved(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				SEARCHES.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEARCHES.clear();
			CACHE.clear();
		});
	}

	private static boolean holdsCompass(ServerPlayer player) {
		return player.getItemInHand(InteractionHand.MAIN_HAND).is(BiomeCompass.COMPASS)
				|| player.getItemInHand(InteractionHand.OFF_HAND).is(BiomeCompass.COMPASS);
	}

	static void openMenu(ServerPlayer player) {
		ServerLevel level = player.level();
		Set<String> here = new HashSet<>();
		for (Holder<Biome> biome : level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes()) {
			biome.unwrapKey().ifPresent(k -> here.add(k.identifier().toString()));
		}
		List<Net.Entry> entries = new ArrayList<>();
		level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(ref -> {
			String id = ref.key().identifier().toString();
			entries.add(new Net.Entry(id, category(ref, id), here.contains(id)));
		});
		ServerPlayNetworking.send(player, new Net.Menu(entries));
	}

	private static int category(Holder<Biome> biome, String id) {
		if (biome.is(ConventionalBiomeTags.IS_CAVE) || biome.is(ConventionalBiomeTags.IS_UNDERGROUND)
				|| id.contains("cave") || id.endsWith("deep_dark")) {
			return Net.UNDERGROUND;
		}
		if (biome.is(BiomeTags.IS_OCEAN) || biome.is(ConventionalBiomeTags.IS_OCEAN)) return Net.OCEAN;
		if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(ConventionalBiomeTags.IS_MOUNTAIN)) return Net.MOUNTAIN;
		return Net.SURFACE;
	}

	static void select(ServerPlayer player, String biomeId) {
		if (!holdsCompass(player)) return;
		if (biomeId.isEmpty()) {
			SEARCHES.remove(player.getUUID());
			player.removeAttached(TARGET);
			send(player, Net.NONE, "", "", BlockPos.ZERO);
			return;
		}
		Identifier id = Identifier.tryParse(biomeId);
		if (id == null) return;
		ServerLevel level = player.level();
		ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, id);
		boolean possible = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
				.anyMatch(b -> b.is(key));
		if (!possible) {
			player.sendOverlayMessage(Component.translatable("bc.wrong_dim"));
			return;
		}
		Search current = SEARCHES.get(player.getUUID());
		if (current != null && current.biomeId.equals(biomeId)) return;

		player.removeAttached(TARGET);
		Search search = new Search(level, key, biomeId, player.blockPosition(),
				category(level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key), biomeId));
		BlockPos cached = CACHE.get(search.cacheKey);
		if (cached != null) {
			SEARCHES.remove(player.getUUID());
			finish(player, search, cached);
		} else {
			SEARCHES.put(player.getUUID(), search); // uma busca por jogador
			send(player, Net.SEARCHING, search.dimension, biomeId, BlockPos.ZERO);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!SEARCHES.isEmpty()) {
			long share = BUDGET_NANOS / SEARCHES.size();
			Iterator<Map.Entry<UUID, Search>> it = SEARCHES.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Search> entry = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				Search search = entry.getValue();
				if (player == null || player.level() != search.level) {
					if (player != null) send(player, Net.NONE, "", "", BlockPos.ZERO);
					it.remove();
					continue;
				}
				if (search.run(System.nanoTime() + share)) {
					it.remove();
					if (search.best == null) {
						send(player, Net.NOT_FOUND, search.dimension, search.biomeId, BlockPos.ZERO);
					} else {
						if (CACHE.size() > 256) CACHE.clear();
						CACHE.put(search.cacheKey, search.best);
						finish(player, search, search.best);
					}
				}
			}
		}
		if (++ticks % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) checkArrival(player);
		}
	}

	private static void finish(ServerPlayer player, Search search, BlockPos pos) {
		player.setAttached(TARGET, new Target(search.dimension, search.biomeId, pos, false));
		send(player, Net.FOUND, search.dimension, search.biomeId, pos);
	}

	private static void checkArrival(ServerPlayer player) {
		Target t = player.getAttached(TARGET);
		if (t == null || t.arrived()) return;
		ServerLevel level = player.level();
		if (!level.dimension().identifier().toString().equals(t.dimension())) return;
		boolean inside = level.getBiome(player.blockPosition()).unwrapKey()
				.map(k -> k.identifier().toString().equals(t.biome())).orElse(false);
		if (inside) {
			player.sendOverlayMessage(Component.translatable("bc.arrived"));
			player.setAttached(TARGET, new Target(t.dimension(), t.biome(), t.pos(), true));
		}
	}

	private static void sendSaved(ServerPlayer player) {
		Target t = player.getAttached(TARGET);
		if (t == null) {
			send(player, Net.NONE, "", "", BlockPos.ZERO);
		} else {
			send(player, Net.FOUND, t.dimension(), t.biome(), t.pos());
		}
	}

	private static void send(ServerPlayer player, int status, String dimension, String biome, BlockPos pos) {
		ServerPlayNetworking.send(player, new Net.State(status, dimension, biome, pos));
	}

	/** Busca em anéis, fatiada entre ticks. Consulta só o gerador: não carrega nem gera chunks. */
	private static final class Search {
		final ServerLevel level;
		final ResourceKey<Biome> biome;
		final String biomeId, dimension, cacheKey;
		final BlockPos origin;
		final int[] heights;
		BlockPos best;
		private int ring, index;

		Search(ServerLevel level, ResourceKey<Biome> biome, String biomeId, BlockPos origin, int category) {
			this.level = level;
			this.biome = biome;
			this.biomeId = biomeId;
			this.origin = origin;
			this.heights = category == Net.UNDERGROUND ? CAVE_Y : SURFACE_Y;
			this.dimension = level.dimension().identifier().toString();
			this.cacheKey = dimension + "|" + biomeId + "|" + (origin.getX() >> 8) + "|" + (origin.getZ() >> 8);
		}

		boolean run(long deadline) {
			while (ring <= MAX_RING) {
				int count = ring == 0 ? 1 : ring * 8;
				while (index < count) {
					sample(index++);
					if (System.nanoTime() >= deadline) return false;
				}
				if (best != null) return true;
				ring++;
				index = 0;
			}
			return true;
		}

		private void sample(int i) {
			int dx = 0, dz = 0;
			if (ring > 0) {
				int side = i / (ring * 2), off = i % (ring * 2) - ring;
				switch (side) {
					case 0 -> { dx = off; dz = -ring; }
					case 1 -> { dx = ring; dz = off; }
					case 2 -> { dx = -off; dz = ring; }
					default -> { dx = -ring; dz = -off; }
				}
			}
			int x = origin.getX() + dx * STEP;
			int z = origin.getZ() + dz * STEP;
			for (int y : heights) {
				if (y < level.getMinY() || y > level.getMaxY()) continue;
				if (level.getUncachedNoiseBiome(x >> 2, y >> 2, z >> 2).is(biome)) {
					BlockPos found = new BlockPos((x & ~3) + 2, (y & ~3) + 2, (z & ~3) + 2);
					if (best == null || found.distSqr(origin) < best.distSqr(origin)) best = found;
					return;
				}
			}
		}
	}
}
