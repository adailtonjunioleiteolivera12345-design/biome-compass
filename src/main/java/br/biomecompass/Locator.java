package br.biomecompass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Toda a busca e o estado ficam no servidor. */
public final class Locator {
	private static final int RADIUS = 6400;

	public record Target(String dimension, String biome, BlockPos pos, boolean arrived, boolean guiding) {
		static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Target::dimension),
				Codec.STRING.fieldOf("biome").forGetter(Target::biome),
				BlockPos.CODEC.fieldOf("pos").forGetter(Target::pos),
				Codec.BOOL.fieldOf("arrived").forGetter(Target::arrived),
				Codec.BOOL.optionalFieldOf("guiding", true).forGetter(Target::guiding)
		).apply(i, Target::new));
	}

	/** Biomas visitados e posições já encontradas (chave "dimensão|bioma"). */
	public record History(List<String> visited, Map<String, BlockPos> known) {
		static final Codec<History> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().fieldOf("visited").forGetter(History::visited),
				Codec.unboundedMap(Codec.STRING, BlockPos.CODEC).fieldOf("known").forGetter(History::known)
		).apply(i, History::new));
	}

	private static final AttachmentType<Target> TARGET = AttachmentRegistry.create(BiomeCompass.id("target"),
			builder -> builder.persistent(Target.CODEC).copyOnDeath());
	private static final AttachmentType<History> HISTORY = AttachmentRegistry.create(BiomeCompass.id("history"),
			builder -> builder.persistent(History.CODEC).copyOnDeath());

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
		History history = history(player);
		String dimension = level.dimension().identifier().toString();
		List<Net.Entry> entries = new ArrayList<>();
		level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(ref -> {
			String id = ref.key().identifier().toString();
			BlockPos known = history.known().get(dimension + "|" + id);
			int distance = known == null ? -1 : (int) Math.sqrt(known.distSqr(player.blockPosition()));
			entries.add(new Net.Entry(id, dimensionOf(ref), here.contains(id),
					history.visited().contains(id), distance));
		});
		int current = dimension.endsWith("the_nether") ? Net.NETHER
				: dimension.endsWith("the_end") ? Net.END : Net.OVERWORLD;
		ServerPlayNetworking.send(player, new Net.Menu(current, entries));
	}

	private static int dimensionOf(Holder<Biome> biome) {
		if (biome.is(BiomeTags.IS_NETHER)) return Net.NETHER;
		if (biome.is(BiomeTags.IS_END)) return Net.END;
		return Net.OVERWORLD;
	}

	private static History history(ServerPlayer player) {
		History history = player.getAttached(HISTORY);
		return history != null ? history : new History(List.of(), Map.of());
	}

	static void select(ServerPlayer player, String biomeId, boolean autoGuide) {
		if (!holdsCompass(player)) return;
		if (biomeId.equals("*")) {
			Target t = player.getAttached(TARGET);
			if (t != null) {
				player.setAttached(TARGET, new Target(t.dimension(), t.biome(), t.pos(), t.arrived(), true));
				syncCompasses(player);
				send(player, Net.FOUND, t.dimension(), t.biome(), t.pos(), Net.NO_ALERT, true);
			}
			return;
		}
		if (biomeId.isEmpty()) {
			SEARCHES.remove(player.getUUID());
			player.removeAttached(TARGET);
			syncCompasses(player);
			send(player, Net.NONE, "", "", BlockPos.ZERO, Net.NO_ALERT, false);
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
		player.removeAttached(TARGET);
		syncCompasses(player);
		Search search = new Search(level, key, biomeId, player.blockPosition(), autoGuide);
		BlockPos cached = CACHE.get(search.cacheKey);
		if (cached != null) {
			SEARCHES.remove(player.getUUID());
			finish(player, search, cached);
		} else {
			SEARCHES.put(player.getUUID(), search); // uma busca por jogador
			send(player, Net.SEARCHING, search.dimension, biomeId, BlockPos.ZERO, Net.NO_ALERT, autoGuide);
		}
	}

	private static void tick(MinecraftServer server) {
		// No máximo uma busca por tick, para não acumular travamentos.
		if (!SEARCHES.isEmpty()) {
			Iterator<Map.Entry<UUID, Search>> it = SEARCHES.entrySet().iterator();
			Map.Entry<UUID, Search> entry = it.next();
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Search search = entry.getValue();
			if (player != null && player.level() == search.level) {
				search.run();
				if (search.best == null) {
					send(player, Net.NOT_FOUND, search.dimension, search.biomeId, BlockPos.ZERO, Net.NO_ALERT, false);
				} else {
					if (CACHE.size() > 256) CACHE.clear();
					CACHE.put(search.cacheKey, search.best);
					finish(player, search, search.best);
				}
			} else if (player != null) {
				send(player, Net.NONE, "", "", BlockPos.ZERO, Net.NO_ALERT, false);
			}
		}
		if (++ticks % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				checkPosition(player);
				syncCompasses(player);
			}
		}
	}

	private static void finish(ServerPlayer player, Search search, BlockPos pos) {
		History history = history(player);
		Map<String, BlockPos> known = new HashMap<>(history.known());
		known.put(search.dimension + "|" + search.biomeId, pos);
		player.setAttached(HISTORY, new History(history.visited(), known));
		player.setAttached(TARGET, new Target(search.dimension, search.biomeId, pos, false, search.autoGuide));
		syncCompasses(player);
		send(player, Net.FOUND, search.dimension, search.biomeId, pos, Net.ALERT_FOUND, search.autoGuide);
	}

	/** Registra o bioma visitado e verifica a chegada ao destino. */
	private static void checkPosition(ServerPlayer player) {
		ServerLevel level = player.level();
		String here = level.getBiome(player.blockPosition()).unwrapKey()
				.map(k -> k.identifier().toString()).orElse("");
		History history = history(player);
		if (!here.isEmpty() && !history.visited().contains(here)) {
			List<String> visited = new ArrayList<>(history.visited());
			visited.add(here);
			player.setAttached(HISTORY, new History(visited, history.known()));
		}
		Target t = player.getAttached(TARGET);
		if (t == null || t.arrived() || !t.biome().equals(here)
				|| !level.dimension().identifier().toString().equals(t.dimension())) return;
		player.setAttached(TARGET, new Target(t.dimension(), t.biome(), t.pos(), true, t.guiding()));
		send(player, Net.FOUND, t.dimension(), t.biome(), t.pos(), Net.ALERT_ARRIVED, t.guiding());
	}

	/** A agulha usa o mesmo mecanismo da bússola de magnetita do jogo. */
	private static void syncCompasses(ServerPlayer player) {
		Target t = player.getAttached(TARGET);
		LodestoneTracker tracker = null;
		if (t != null && t.guiding()) {
			ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(t.dimension()));
			tracker = new LodestoneTracker(Optional.of(GlobalPos.of(dimension, t.pos())), false);
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.is(BiomeCompass.COMPASS)
					|| Objects.equals(stack.get(DataComponents.LODESTONE_TRACKER), tracker)) continue;
			if (tracker == null) {
				stack.remove(DataComponents.LODESTONE_TRACKER);
			} else {
				stack.set(DataComponents.LODESTONE_TRACKER, tracker);
			}
		}
	}

	private static void sendSaved(ServerPlayer player) {
		Target t = player.getAttached(TARGET);
		if (t == null) {
			send(player, Net.NONE, "", "", BlockPos.ZERO, Net.NO_ALERT, false);
		} else {
			send(player, Net.FOUND, t.dimension(), t.biome(), t.pos(), Net.NO_ALERT, t.guiding());
		}
	}

	private static void send(ServerPlayer player, int status, String dimension, String biome, BlockPos pos,
			int alert, boolean guiding) {
		ServerPlayNetworking.send(player, new Net.State(status, dimension, biome, pos, alert, guiding));
	}

	/** Usa a mesma busca do /locate biome: consulta o gerador, sem carregar nem gerar chunks. */
	private static final class Search {
		final ServerLevel level;
		final ResourceKey<Biome> biome;
		final String biomeId, dimension, cacheKey;
		final BlockPos origin;
		final boolean autoGuide;
		BlockPos best;

		Search(ServerLevel level, ResourceKey<Biome> biome, String biomeId, BlockPos origin, boolean autoGuide) {
			this.autoGuide = autoGuide;
			this.level = level;
			this.biome = biome;
			this.biomeId = biomeId;
			this.origin = origin;
			this.dimension = level.dimension().identifier().toString();
			this.cacheKey = dimension + "|" + biomeId + "|" + (origin.getX() >> 8) + "|" + (origin.getZ() >> 8);
		}

		void run() {
			var found = level.findClosestBiome3d(holder -> holder.is(biome), origin, RADIUS, 32, 32);
			if (found != null) {
				best = found.getFirst();
			}
		}
	}
}
