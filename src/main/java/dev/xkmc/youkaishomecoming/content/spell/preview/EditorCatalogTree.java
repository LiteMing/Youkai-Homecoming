package dev.xkmc.youkaishomecoming.content.spell.preview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** UI-only selection state shared by resource directories and ordered option menus. */
public final class EditorCatalogTree {

	public record Entry(String id, String label, String folder, String searchText, boolean enabled) {
		public Entry(String id, String label, String folder) { this(id, label, folder, "", true); }
	}
	public record Row(String key, String id, String label, int depth, boolean expanded, int count, boolean enabled) {
		public boolean folder() { return id == null; }
	}

	private static final Comparator<String> ORDER = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());
	private final List<Entry> entries;
	private final String current;
	private final Map<String, String> folderDefaults;
	private final boolean sorted;
	private final Set<String> expanded = new HashSet<>();
	private List<Row> rows = List.of();
	private String query = "";
	private int scroll;
	private int cursor = -1;
	private int visible = 10;

	public EditorCatalogTree(List<Entry> entries, String current) {
		this(entries, current, Map.of());
	}

	/** A selectable package may default to one entry; an empty default means expand only. */
	public EditorCatalogTree(List<Entry> entries, String current, Map<String, String> folderDefaults) {
		this(entries, current, folderDefaults, true);
	}

	/** Flat choices keep caller order: enum order and Cancel before Delete are meaningful. */
	public static EditorCatalogTree choices(List<Entry> entries, String current) {
		return new EditorCatalogTree(entries, current, Map.of(), false);
	}

	private EditorCatalogTree(List<Entry> entries, String current, Map<String, String> folderDefaults, boolean sorted) {
		Map<String, Entry> unique = new LinkedHashMap<>();
		for (Entry entry : entries) unique.putIfAbsent(entry.id(), entry);
		this.entries = List.copyOf(unique.values());
		this.current = current == null ? "" : current;
		this.folderDefaults = Map.copyOf(folderDefaults);
		this.sorted = sorted;
		expandSelection();
		rebuild();
		cursor = indexOf(selectionKey());
		ensureVisible();
	}

	public List<Row> rows() { return rows; }
	public int scroll() { return scroll; }
	public int cursor() { return cursor; }
	public int entryCount() { return entries.size(); }
	public boolean selected(Row row) {
		return current.equals(row.id()) || !current.isEmpty() && current.equals(folderDefaults.get(row.key()));
	}
	public String defaultSelection(Row row) { return folderDefaults.get(row.key()); }

	/** Returns the selected ID, or keeps the popup open after expanding/collapsing. */
	public String activate(int index, boolean expandOnly) {
		if (index < 0 || index >= rows.size()) return null;
		Row row = rows.get(index);
		if (!row.enabled()) return null;
		if (!row.folder()) return row.id();
		String choice = defaultSelection(row);
		if (!expandOnly && choice != null && !choice.isEmpty()) return choice;
		toggle(index);
		return null;
	}

	public void viewport(int visible) {
		if (this.visible == visible) return;
		this.visible = Math.max(1, visible);
		ensureVisible();
	}

	public void filter(String text) {
		String next = text.trim().toLowerCase(Locale.ROOT);
		if (query.equals(next)) return;
		query = next;
		expanded.clear();
		if (query.isEmpty()) expandSelection();
		else for (Entry entry : entries) if (matches(entry)) {
			String folder = entry.folder();
			// A package-name search reveals packages without flooding the list with submodels.
			// Searching for an entry itself still reveals that matching entry.
			for (String ancestor = folder; !ancestor.isEmpty(); ancestor = parent(ancestor)) {
				if (folderDefaults.containsKey(ancestor) && ancestor.toLowerCase(Locale.ROOT).contains(query)) {
					folder = parent(ancestor);
					break;
				}
			}
			expandParents(folder);
		}
		rebuild();
		scroll = 0;
		cursor = query.isEmpty() ? indexOf(selectionKey()) : (rows.isEmpty() ? -1 : 0);
		ensureVisible();
	}

	public void toggle(int index) {
		if (index < 0 || index >= rows.size() || !rows.get(index).folder()) return;
		Row folder = rows.get(index);
		int screenRow = index - scroll;
		if (!expanded.remove(folder.key())) expanded.add(folder.key());
		rebuild();
		cursor = indexOf(folder.key());
		// Keep the folder the user clicked at the same screen row.
		scroll = cursor - screenRow;
		clampScroll();
	}

	public void move(int delta) {
		cursor = rows.isEmpty() ? -1 : Math.max(0, Math.min(rows.size() - 1, cursor + delta));
		ensureVisible();
	}

	public void cursor(int index) { cursor = index >= 0 && index < rows.size() ? index : -1; }
	public void scrollBy(int delta) { scroll += delta; clampScroll(); }
	public void scrollTo(int offset) { scroll = offset; clampScroll(); }

	private void ensureVisible() {
		if (cursor >= 0) {
			if (cursor < scroll) scroll = cursor;
			if (cursor >= scroll + visible) scroll = cursor - visible + 1;
		}
		clampScroll();
	}

	private void clampScroll() { scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visible), scroll)); }
	private int indexOf(String key) {
		for (int i = 0; i < rows.size(); i++) if (rows.get(i).key().equals(key)) return i;
		return -1;
	}

	private boolean matches(Entry entry) {
		return entry.id().toLowerCase(Locale.ROOT).contains(query)
				|| entry.label().toLowerCase(Locale.ROOT).contains(query)
				|| entry.searchText().toLowerCase(Locale.ROOT).contains(query);
	}

	private String selectedPackage() {
		if (!current.isEmpty()) for (var choice : folderDefaults.entrySet())
			if (current.equals(choice.getValue())) return choice.getKey();
		return null;
	}

	private String selectionKey() {
		String pack = selectedPackage();
		return pack == null ? "item:" + current : pack;
	}

	private void expandSelection() {
		String pack = selectedPackage();
		if (pack != null) expandParents(parent(pack));
		else entries.stream().filter(entry -> entry.id().equals(current)).findFirst()
				.ifPresent(entry -> expandParents(entry.folder()));
	}

	private static String parent(String path) {
		int slash = path.lastIndexOf('/');
		return slash < 0 ? "" : path.substring(0, slash);
	}

	private void expandParents(String folder) {
		while (!folder.isEmpty()) {
			expanded.add(folder);
			int slash = folder.lastIndexOf('/');
			folder = slash < 0 ? "" : folder.substring(0, slash);
		}
	}

	private void rebuild() {
		Directory root = new Directory("");
		for (Entry entry : entries) {
			if (!matches(entry)) continue;
			Directory node = root;
			String path = "";
			if (!entry.folder().isEmpty()) for (String part : entry.folder().split("/")) {
				path = path.isEmpty() ? part : path + "/" + part;
				String key = path;
				node = node.children.computeIfAbsent(part, ignored -> new Directory(key));
				node.count++;
			}
			node.items.add(entry);
		}
		List<Row> result = new ArrayList<>();
		append(root, 0, result);
		rows = List.copyOf(result);
	}

	private void append(Directory parent, int depth, List<Row> result) {
		for (var child : parent.children.entrySet()) {
			Directory node = child.getValue();
			boolean open = expanded.contains(node.path);
			result.add(new Row(node.path, null, child.getKey(), depth, open, node.count, true));
			if (open) append(node, depth + 1, result);
		}
		if (sorted) parent.items.sort(Comparator.comparing(Entry::id, ORDER));
		for (Entry entry : parent.items) result.add(new Row("item:" + entry.id(), entry.id(), entry.label(), depth, false, 0, entry.enabled()));
	}

	private static final class Directory {
		final String path;
		final Map<String, Directory> children = new java.util.TreeMap<>(ORDER);
		final List<Entry> items = new ArrayList<>();
		int count;
		Directory(String path) { this.path = path; }
	}
}
