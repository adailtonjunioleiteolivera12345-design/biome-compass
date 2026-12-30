package br.biomecompass.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import br.biomecompass.Net;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class BiomeScreen extends Screen {
	private static final String[] TABS = {"bc.all", "bc.surface", "bc.ocean", "bc.mountain", "bc.underground"};

	private final List<Net.Entry> all;
	private final List<Button> rows = new ArrayList<>();
	private final List<Net.Entry> shown = new ArrayList<>();
	private String query = "";
	private int tab, page, perPage, left, panel;

	public BiomeScreen(List<Net.Entry> biomes) {
		super(Component.translatable("bc.title"));
		this.all = new ArrayList<>(biomes);
		this.all.sort(Comparator.comparing((Net.Entry e) -> !e.available())
				.thenComparing(e -> BiomeCompassClient.biomeName(e.id()).getString()));
	}

	@Override
	protected void init() {
		panel = Math.min(330, width - 10);
		left = (width - panel) / 2;
		perPage = Math.max(1, (height - 96) / 22);

		EditBox search = new EditBox(font, left, 20, panel, 18, Component.translatable("bc.search"));
		search.setHint(Component.translatable("bc.search"));
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			page = 0;
			refresh();
		});
		addRenderableWidget(search);

		int tabWidth = panel / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			int index = i;
			addRenderableWidget(Button.builder(Component.translatable(TABS[i]), b -> {
				tab = index;
				page = 0;
				refresh();
			}).bounds(left + i * tabWidth, 42, tabWidth - 2, 18).build());
		}

		int bottom = height - 24;
		addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; refresh(); })
				.bounds(left, bottom, 24, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; refresh(); })
				.bounds(left + 26, bottom, 24, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("bc.cancel"), b -> choose(""))
				.bounds(left + 56, bottom, panel - 138, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("bc.close"), b -> onClose())
				.bounds(left + panel - 78, bottom, 78, 20).build());

		rows.clear();
		refresh();
		setInitialFocus(search);
	}

	private static String normalize(String s) {
		return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
	}

	private void refresh() {
		rows.forEach(this::removeWidget);
		rows.clear();
		shown.clear();

		String wanted = normalize(query.trim());
		List<Net.Entry> filtered = all.stream()
				.filter(e -> tab == 0 || e.category() == tab - 1)
				// nome no idioma do jogo, nome em inglês (vindo do ID) ou o próprio ID
				.filter(e -> normalize(BiomeCompassClient.biomeName(e.id()).getString()).contains(wanted)
						|| e.id().replace('_', ' ').contains(wanted) || e.id().contains(wanted))
				.toList();
		int pages = Math.max(1, (filtered.size() + perPage - 1) / perPage);
		page = Math.floorMod(page, pages);

		for (int i = page * perPage; i < Math.min(filtered.size(), (page + 1) * perPage); i++) {
			Net.Entry e = filtered.get(i);
			Component label = BiomeCompassClient.biomeName(e.id());
			if (!e.available()) label = label.copy().append(" ").append(Component.translatable("bc.unavailable"));
			Button button = Button.builder(label, b -> choose(e.id()))
					.bounds(left + 22, 66 + rows.size() * 22, panel - 22, 20).build();
			button.active = e.available();
			addRenderableWidget(button);
			rows.add(button);
			shown.add(e);
		}
	}

	private void choose(String id) {
		ClientPlayNetworking.send(new Net.Select(id));
		onClose();
	}

	private static ItemStack icon(Net.Entry e) {
		String id = e.id();
		if (id.contains("desert") || id.contains("beach")) return new ItemStack(Items.SAND);
		if (id.contains("mushroom")) return new ItemStack(Items.RED_MUSHROOM);
		if (id.contains("cherry")) return new ItemStack(Items.CHERRY_SAPLING);
		if (id.contains("deep_dark")) return new ItemStack(Items.SCULK);
		if (id.contains("lush")) return new ItemStack(Items.MOSS_BLOCK);
		if (id.contains("dripstone")) return new ItemStack(Items.POINTED_DRIPSTONE);
		if (id.contains("snow") || id.contains("frozen") || id.contains("ice")) return new ItemStack(Items.SNOWBALL);
		if (id.contains("nether") || id.contains("crimson")) return new ItemStack(Items.NETHERRACK);
		if (id.contains("the_end") || id.contains("end_")) return new ItemStack(Items.END_STONE);
		if (e.category() == Net.OCEAN) return new ItemStack(Items.WATER_BUCKET);
		if (e.category() == Net.MOUNTAIN || e.category() == Net.UNDERGROUND) return new ItemStack(Items.STONE);
		if (id.contains("forest") || id.contains("taiga") || id.contains("jungle")) return new ItemStack(Items.OAK_SAPLING);
		return new ItemStack(Items.GRASS_BLOCK);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xC0050A07);
		g.fill(left - 5, 3, left + panel + 5, height - 1, 0xFFC9A23A);
		g.fill(left - 4, 4, left + panel + 4, height - 2, 0xF0101812);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		g.centeredText(font, title, width / 2, 8, 0xFFFFD866);
		for (int i = 0; i < shown.size(); i++) g.item(icon(shown.get(i)), left + 2, 68 + i * 22);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
