package br.biomecompass.client;

import java.util.HashSet;
import java.util.Set;

import br.biomecompass.BiomeCompass;
import br.biomecompass.Net;
import br.biomecompass.client.Prefs.Option;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public class BiomeCompassClient implements ClientModInitializer {
	static Net.State state;
	private static final Set<String> ALERTED = new HashSet<>();

	@Override
	public void onInitializeClient() {
		Prefs.load();
		ClientPlayNetworking.registerGlobalReceiver(Net.Menu.TYPE, (payload, context) ->
				context.client().execute(() -> context.client().gui.setScreen(
						new BiomeScreen(payload.currentDim(), payload.biomes()))));
		ClientPlayNetworking.registerGlobalReceiver(Net.State.TYPE, (payload, context) ->
				context.client().execute(() -> {
					state = payload;
					alert(payload);
				}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			state = null;
			ALERTED.clear();
		});
		HudElementRegistry.addLast(BiomeCompass.id("hud"), BiomeCompassClient::hud);
	}

	static Component biomeName(String id) {
		return Component.translatable("biome." + id.replace(':', '.').replace('/', '.'));
	}

	private static void alert(Net.State s) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || s.alert() == Net.NO_ALERT || !Prefs.on(Option.ALERTS)) return;
		if (!ALERTED.add(s.alert() + "|" + s.biome()) && Prefs.on(Option.HIDE_REPEATED)) return;
		Component message = Component.translatable(s.alert() == Net.ALERT_ARRIVED ? "bc.arrived" : "bc.found")
				.copy().append(" - ").append(biomeName(s.biome()));
		int where = Prefs.get(Option.ALERT_WHERE);
		if (where != 1) player.sendOverlayMessage(message);
		if (where != 0) player.sendSystemMessage(message);
	}

	/** Painel só com informações; a direção é mostrada pela agulha da bússola. */
	private static void hud(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		Net.State s = state;
		if (player == null || mc.level == null || s == null || s.status() == Net.NONE) return;
		if (!player.getItemInHand(InteractionHand.MAIN_HAND).is(BiomeCompass.COMPASS)
				&& !player.getItemInHand(InteractionHand.OFF_HAND).is(BiomeCompass.COMPASS)) return;

		int[] theme = Prefs.theme();
		float scale = 0.75f + 0.25f * Prefs.get(Option.TEXT);
		int w = 170;
		int h = s.status() == Net.FOUND ? 68 : 46;

		g.pose().pushMatrix();
		g.pose().translate(g.guiWidth() - w * scale - 6, 6);
		g.pose().scale(scale, scale);
		g.fill(-1, -1, w + 1, h + 1, theme[0]);
		g.fill(0, 0, w, h, theme[1]);
		g.text(mc.font, biomeName(s.biome()), 6, 6, theme[2], true);

		if (s.status() != Net.FOUND) {
			String key = s.status() == Net.SEARCHING ? "bc.searching" : "bc.not_found";
			g.textWithWordWrap(mc.font, Component.translatable(key), 6, 20, w - 12, 0xFFFFFFFF);
			g.pose().popMatrix();
			return;
		}
		int y = 18;
		int format = Prefs.get(Option.FORMAT);
		if (format != 0) {
			g.text(mc.font, "X: " + s.pos().getX() + "  Y: " + s.pos().getY() + "  Z: " + s.pos().getZ(),
					6, y, 0xFFFFD866, true);
			y += 12;
		}
		if (!mc.level.dimension().identifier().toString().equals(s.dimension())) {
			g.text(mc.font, Component.translatable("bc.other_dim"), 6, y, 0xFFFF7777, true);
		} else {
			double dx = s.pos().getX() + 0.5 - player.getX();
			double dz = s.pos().getZ() + 0.5 - player.getZ();
			int dy = s.pos().getY() - player.getBlockY();
			if (format != 1 && Prefs.on(Option.DISTANCE)) {
				g.text(mc.font, Component.translatable("bc.distance", (int) Math.round(Math.hypot(dx, dz))),
						6, y, 0xFFFFFFFF, true);
				y += 12;
			}
			g.text(mc.font, "Y " + (dy >= 0 ? "▲ " : "▼ ") + Math.abs(dy) + "   " + cardinal(dx, dz),
					6, y, 0xFFFFFFFF, true);
		}
		g.text(mc.font, Component.translatable(s.guiding() ? "bc.found" : "bc.paused"), 6, h - 12, theme[2], true);
		g.pose().popMatrix();
	}

	/** Direção fixa do mundo: Norte = -Z, Leste = +X. */
	private static String cardinal(double dx, double dz) {
		String[] names = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};
		double deg = Math.toDegrees(Math.atan2(dx, -dz));
		return names[Math.floorMod((int) Math.round(deg / 45.0), 8)];
	}
}
