package dev.xkmc.youkaishomecoming.content.spell.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Standalone checks: no Minecraft bootstrap, client launch or full test suite. */
public final class EditorCatalogTreeTest {

	private static int checks;

	public static void main(String[] args) {
		var models = List.of(
				new EditorCatalogTree.Entry("YH内置/remilia/main", "main", "YH内置/remilia"),
				new EditorCatalogTree.Entry("YH内置/remilia/trident", "trident", "YH内置/remilia"),
				new EditorCatalogTree.Entry("touhou/Marisa/main", "main", "touhou/Marisa"),
				new EditorCatalogTree.Entry("touhou/Marisa/vehicle/minecraft:boat", "boat", "touhou/Marisa/vehicle"));
		var closed = new EditorCatalogTree(models, "");
		check("all folders initially closed", closed.rows().size() == 2 && closed.rows().stream().allMatch(EditorCatalogTree.Row::folder));
		closed.toggle(index(closed, "YH内置"));
		check("opening a parent does not open its descendants", closed.rows().stream().anyMatch(row -> row.key().equals("YH内置/remilia"))
				&& closed.rows().stream().noneMatch(row -> row.id() != null));
		closed.toggle(index(closed, "YH内置/remilia"));
		check("main and submodels retain complete references", closed.rows().stream().filter(row -> row.id() != null).map(EditorCatalogTree.Row::id).toList()
				.equals(List.of("YH内置/remilia/main", "YH内置/remilia/trident")));

		var focused = new EditorCatalogTree(models, "touhou/Marisa/vehicle/minecraft:boat");
		focused.viewport(2);
		check("opens only the selected ancestry", !focused.rows().get(index(focused, "YH内置")).expanded());
		check("selected entry is in the viewport", focused.cursor() >= focused.scroll() && focused.cursor() < focused.scroll() + 2);
		check("three nested directories retain their depth", focused.rows().get(focused.cursor()).depth() == 3);
		check("entry ID stays intact", focused.selected(focused.rows().get(focused.cursor())));

		focused.filter("TRIDENT");
		check("ID search ignores case", focused.rows().stream().filter(row -> row.id() != null).count() == 1);
		check("filter reveals matching descendants", focused.rows().stream().anyMatch(row -> "YH内置/remilia/trident".equals(row.id())));
		focused.toggle(index(focused, "YH内置"));
		check("a filtered folder can remain closed", focused.rows().size() == 1 && !focused.rows().get(0).expanded());
		focused.filter("no_such_model");
		check("empty search results retain a valid empty state", focused.rows().isEmpty() && focused.cursor() == -1 && focused.scroll() == 0);
		focused.filter("");
		check("clearing search returns to the actual selection", focused.selected(focused.rows().get(focused.cursor())));

		List<EditorCatalogTree.Entry> spells = new ArrayList<>();
		for (int i = 0; i < 30; i++) spells.add(new EditorCatalogTree.Entry("yh:folder_" + i + "/spell", "Spell " + i, "yh/folder_" + i));
		var scrolling = new EditorCatalogTree(spells, "");
		scrolling.viewport(5);
		scrolling.toggle(index(scrolling, "yh"));
		scrolling.scrollBy(12);
		int folderIndex = scrolling.scroll() + 2;
		String folder = scrolling.rows().get(folderIndex).key();
		scrolling.toggle(folderIndex);
		check("expanding a folder preserves its screen row", index(scrolling, folder) - scrolling.scroll() == 2);
		scrolling.toggle(index(scrolling, folder));
		check("collapsing a folder preserves its screen row", index(scrolling, folder) - scrolling.scroll() == 2);
		scrolling.filter("yh:folder_29/spell");
		check("spell ID search is independent of the display name", scrolling.rows().stream().anyMatch(row -> "yh:folder_29/spell".equals(row.id())));

		var packageDefaults = Map.of("YH内置/remilia", "YH内置/remilia/main", "touhou/Marisa", "touhou/Marisa/main");
		var packages = new EditorCatalogTree(models, "YH内置/remilia/main", packageDefaults);
		int remilia = index(packages, "YH内置/remilia");
		check("main selection focuses the collapsed package", packages.cursor() == remilia && !packages.rows().get(remilia).expanded());
		check("package row marks the selected main", packages.selected(packages.rows().get(remilia)));
		check("clicking a package selects its main", "YH内置/remilia/main".equals(packages.activate(remilia, false)));
		check("clicking the arrow expands without selecting main", packages.activate(remilia, true) == null && packages.rows().get(remilia).expanded());
		check("submodels remain selectable", "YH内置/remilia/trident".equals(packages.activate(index(packages, "item:YH内置/remilia/trident"), false)));
		packages.filter("remilia");
		check("package name search reveals a collapsed package", !packages.rows().get(index(packages, "YH内置/remilia")).expanded() && packages.rows().stream().allMatch(EditorCatalogTree.Row::folder));
		packages.filter("trident");
		check("submodel ID search reveals that submodel", packages.rows().stream().anyMatch(row -> "YH内置/remilia/trident".equals(row.id())));
		packages.filter("");
		check("clearing a model search focuses its selected package", packages.cursor() == index(packages, "YH内置/remilia"));
		var submodelFocus = new EditorCatalogTree(models, "touhou/Marisa/vehicle/minecraft:boat", packageDefaults);
		check("explicit nested submodel selection remains focused", submodelFocus.selected(submodelFocus.rows().get(submodelFocus.cursor())));
		var withoutMain = new EditorCatalogTree(List.of(
				new EditorCatalogTree.Entry("projectiles/spear/trident", "trident", "projectiles/spear")),
				"", Map.of("projectiles/spear", ""));
		withoutMain.filter("spear");
		int spear = index(withoutMain, "projectiles/spear");
		check("a package without main expands on a row click", withoutMain.activate(spear, false) == null && withoutMain.rows().get(spear).expanded());
		check("a package without main exposes its actual model", withoutMain.rows().stream().anyMatch(row -> "projectiles/spear/trident".equals(row.id())));
		var options = EditorCatalogTree.choices(List.of(
				new EditorCatalogTree.Entry("movement", "移动方向", ""),
				new EditorCatalogTree.Entry("target", "目标", ""),
				new EditorCatalogTree.Entry("fixed", "固定方向", "")), "fixed");
		options.viewport(2);
		check("flat menus preserve caller order", options.rows().stream().map(EditorCatalogTree.Row::id).toList()
				.equals(List.of("movement", "target", "fixed")));
		check("ordered choices focus the current value", options.cursor() == 2 && options.scroll() == 1);
		options.filter("移动");
		check("localized option labels are searchable", options.rows().size() == 1 && "movement".equals(options.rows().get(0).id()));
		check("filtered selection returns the actual value", "movement".equals(options.activate(0, false)));
		options.filter("TARGET");
		check("flat option IDs remain searchable", options.rows().size() == 1 && "target".equals(options.rows().get(0).id()));
		options.filter("");
		check("clearing a flat filter restores the selected value", options.cursor() == 2 && options.scroll() == 1);
		var missing = EditorCatalogTree.choices(List.of(new EditorCatalogTree.Entry("known", "Known", "")), "missing");
		check("unknown current values do not silently select the first option", missing.cursor() == -1
				&& missing.rows().stream().noneMatch(missing::selected));
		var confirmation = EditorCatalogTree.choices(List.of(
				new EditorCatalogTree.Entry("cancel", "取消", ""),
				new EditorCatalogTree.Entry("delete", "删除", "")), "cancel");
		check("confirmation defaults to Cancel", "cancel".equals(confirmation.activate(confirmation.cursor(), false)));
		var disabled = EditorCatalogTree.choices(List.of(
				new EditorCatalogTree.Entry("save", "保存", "", "", false),
				new EditorCatalogTree.Entry("help", "帮助", "")), "save");
		check("disabled actions cannot be activated", !disabled.rows().get(0).enabled() && disabled.activate(0, false) == null);
		disabled.move(1);
		check("keyboard can reach an enabled action after a disabled one", "help".equals(disabled.activate(disabled.cursor(), false)));
		var tags = EditorCatalogTree.choices(List.of(
				new EditorCatalogTree.Entry("", "无", ""),
				new EditorCatalogTree.Entry("character:reimu", "博丽灵梦", "", "Hakurei Reimu", true)), null);
		check("empty-valued None remains selectable", "".equals(tags.activate(tags.cursor(), false)));
		tags.filter("hakurei");
		check("existing upload search aliases are preserved", tags.rows().size() == 1 && "character:reimu".equals(tags.rows().get(0).id()));
		System.out.println("EditorCatalogTreeTest: " + checks + " checks passed");
	}

	private static int index(EditorCatalogTree tree, String key) {
		for (int i = 0; i < tree.rows().size(); i++) if (tree.rows().get(i).key().equals(key)) return i;
		throw new AssertionError("Missing row: " + key);
	}

	private static void check(String label, boolean condition) {
		checks++;
		if (!condition) throw new AssertionError(label);
	}
}
