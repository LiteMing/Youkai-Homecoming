package dev.xkmc.youkaishomecoming.content.spell.preview;

import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.HitBehavior;
import dev.xkmc.youkaishomecoming.compat.ysm.YSMClientCompat;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmModelCatalogBridge;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmClientPresentationBridge;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellTitleRenderer;
import dev.xkmc.youkaishomecoming.content.spell.condition.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.mover.FormulaExpr;
import dev.xkmc.youkaishomecoming.content.spell.mover.TracingMover;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellMovementDirective;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Editor panel for editing SpellAction properties within the preview screen.
 * Supports editing all action types and a type selector mode for creating new actions.
 */
@OnlyIn(Dist.CLIENT)
public class ActionEditorPanel {

	private static final int ROW_HEIGHT = 20;
	private static final int SECTION_HEADER_HEIGHT = 14;
	private static final int LABEL_WIDTH = 70;
	private static final int PADDING = 4;
	private static final int DROPDOWN_ITEM_H = 16;
	private static final int DROPDOWN_MAX_VISIBLE = 10;
	private static final int STRING_DROPDOWN_W = 14;
	private enum SpellHealthTargetType { NONE, PHASE, SPELL }

	private static final String[] CONDITION_TYPES = {
			"tick_interval", "health_below", "health_above", "tick_elapsed",
			"distance_above", "distance_below", "hit_count",
			"target_on_ground", "target_speed", "random_chance",
			"target_health_below", "target_health_above",
			"target_is_flying", "target_is_fallflying", "caster_low_speed",
			"hit_entity_is_player",
			"dynamic_tick_interval", "entity_trait", "entity_flag", "compare",
			"difficulty_equals", "difficulty_above",
			"variable_check", "always", "not", "and", "or"
	};

	private static final String[] AIM_MODE_TYPES = {
			"target", "direction_to_target", "fixed", "caster_facing", "target_facing", "source_direction",
			"angle_offset", "variable_angle", "random_angle"
	};

	private final Consumer<AbstractWidget> addWidget;
	private final Consumer<AbstractWidget> removeWidget;
	private final Consumer<SpellAction> onActionChanged;
	private final Runnable onDeleteAction;
	private java.util.function.Supplier<List<ResourceLocation>> phaseOptionsSupplier = List::of;
	private java.util.function.Function<ResourceLocation, String> phaseDisplayFormatter = ResourceLocation::toString;
	private java.util.function.Supplier<List<ResourceLocation>> spellOptionsSupplier = List::of;
	private java.util.function.Supplier<String> ysmPreviewModel = () -> "";
	/** UI-only model context for the hint picker on a ysm_render action. */
	private String ysmClipCatalogModel = "";
	private String spellTitleImageNamespace = "";
	private EditBox spellTitleImageEditBox;
	private int spellTitleImageCatalogVersion = -1;
	private List<String> spellTitleImageCatalog = List.of();
	private final SpellTitleRenderer spellTitleImagePreview = new SpellTitleRenderer();
	public void setYsmPreviewModel(java.util.function.Supplier<String> supplier) { ysmPreviewModel = supplier; }
	private java.util.function.Function<ResourceLocation, String> spellDisplayFormatter = ResourceLocation::toString;
	private java.util.function.Supplier<ActionListPanel.ActionPath> actionPathSupplier = () -> null;
	private java.util.function.Supplier<String> spellDisplayNameSupplier = () -> "";
	private Consumer<String> spellDisplayNameUpdater = value -> {};
	private Function<SpellInitializationLinks.Kind, SpellAction> initializationLinkSupplier = kind -> null;
	private java.util.function.BiConsumer<SpellInitializationLinks.Kind, SpellAction> initializationLinkUpdater = (kind, action) -> {};
	private Consumer<SpellInitializationLinks.Kind> initializationLinkSelector = kind -> {};
	private Supplier<SpellAction> invulnerabilityFreezeSupplier = () -> null;
	private Consumer<SpellAction> invulnerabilityFreezeUpdater = action -> {};
	private Supplier<SpellCardType> cardTypeSupplier = () -> SpellCardType.NORMAL;

	private int x, y, w, h;
	private SpellAction currentAction;
	private ActionListPanel.ActionPath currentActionPath;
	private int actionIndex = -1;
	private final List<EditorRow> rows = new ArrayList<>();
	private final EditorViewRefresh viewRefresh = new EditorViewRefresh(this::rebuildCurrentView);
	private int scrollOffset = 0;
	private final Map<ActionListPanel.ActionPath, Integer> scrollStateMap = new HashMap<>();
	private boolean widgetsRegistered = false;
	private boolean widgetsVisible = true;
	private boolean scrollbarDragging = false;

	// Depth tracking for nested mover editors
	private int currentDepth = 0;
	// While editing fixed_dir, nested mover callbacks must resolve the inner config
	// instead of the outer action mover. This remains active until the selected
	// action changes; the resolver only unwraps an actual fixed_dir mover.
	private boolean editingFixedDirInner = false;
	// Collapsed sections: key = section label at specific row index.
	// Session-scoped (static) so folding survives the screen rebuilds triggered by
	// mode/language/layout changes — the panel itself is re-instantiated each time.
	private static final java.util.Set<String> collapsedSections = new java.util.HashSet<>();

	// Type selector mode
	private boolean typeSelectorMode = false;
	private Consumer<SpellAction> typeSelectorCallback;

	// Dropdown overlay state

	public ActionEditorPanel(Consumer<AbstractWidget> addWidget,
							 Consumer<AbstractWidget> removeWidget,
							 Consumer<SpellAction> onActionChanged,
							 Runnable onDeleteAction) {
		this.addWidget = addWidget;
		this.removeWidget = removeWidget;
		this.onActionChanged = onActionChanged;
		this.onDeleteAction = onDeleteAction;
	}

	public void setBounds(int x, int y, int w, int h) {
		boolean changed = (this.x != x || this.y != y || this.w != w || this.h != h);
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		if (changed && widgetsRegistered) {
			layoutWidgets();
		}
	}

	public void setAction(SpellAction action, int index) {
		ActionListPanel.ActionPath path = actionPathSupplier.get();
		if (action == currentAction && index == actionIndex
				&& java.util.Objects.equals(path, currentActionPath)) return;
		if (index != actionIndex || !java.util.Objects.equals(path, currentActionPath)) ysmClipCatalogModel = "";
		spellTitleImageNamespace = SpellInitializationLinks.unwrap(action) instanceof ShowSpellTitleAction title
				? title.presentation().background().map(ResourceLocation::getNamespace).orElse("") : "";
		// Save current scroll state before switching
		if (currentActionPath != null) {
			scrollStateMap.put(currentActionPath, scrollOffset);
		}
		editingFixedDirInner = false;
		this.currentAction = action;
		this.currentActionPath = path;
		this.actionIndex = index;
		this.scrollOffset = path == null ? 0 : scrollStateMap.getOrDefault(path, 0);
		this.typeSelectorMode = false;
		refreshCurrentView();
	}

	public void clearAction() {
		editingFixedDirInner = false;
		currentAction = null;
		currentActionPath = null;
		actionIndex = -1;
		typeSelectorMode = false;
		refreshCurrentView();
	}

	/**
	 * Clears all stored scroll state entries.
	 * Called when actions are deleted or reordered (indices may shift),
	 * making previously stored scroll positions invalid.
	 */
	public void clearScrollState() {
		scrollStateMap.clear();
	}

	public void showTypeSelector(Consumer<SpellAction> onCreated) {
		editingFixedDirInner = false;
		currentAction = null;
		currentActionPath = null;
		actionIndex = -1;
		typeSelectorMode = true;
		typeSelectorCallback = onCreated;
		refreshCurrentView();
	}

	public void setPhaseOptions(java.util.function.Supplier<List<ResourceLocation>> supplier,
								java.util.function.Function<ResourceLocation, String> formatter) {
		this.phaseOptionsSupplier = supplier != null ? supplier : List::of;
		this.phaseDisplayFormatter = formatter != null ? formatter : ResourceLocation::toString;
	}

	public void setSpellOptions(java.util.function.Supplier<List<ResourceLocation>> supplier,
								java.util.function.Function<ResourceLocation, String> formatter) {
		this.spellOptionsSupplier = supplier != null ? supplier : List::of;
		this.spellDisplayFormatter = formatter != null ? formatter : ResourceLocation::toString;
	}

	public void setActionPathSupplier(java.util.function.Supplier<ActionListPanel.ActionPath> supplier) {
		this.actionPathSupplier = supplier != null ? supplier : () -> null;
	}

	public void setSpellInitializationAccess(java.util.function.Supplier<String> displayNameSupplier,
			Consumer<String> displayNameUpdater,
			Function<SpellInitializationLinks.Kind, SpellAction> linkSupplier,
			java.util.function.BiConsumer<SpellInitializationLinks.Kind, SpellAction> linkUpdater,
			Consumer<SpellInitializationLinks.Kind> linkSelector) {
		this.spellDisplayNameSupplier = displayNameSupplier != null ? displayNameSupplier : () -> "";
		this.spellDisplayNameUpdater = displayNameUpdater != null ? displayNameUpdater : value -> {};
		this.initializationLinkSupplier = linkSupplier != null ? linkSupplier : kind -> null;
		this.initializationLinkUpdater = linkUpdater != null ? linkUpdater : (kind, action) -> {};
		this.initializationLinkSelector = linkSelector != null ? linkSelector : kind -> {};
	}

	public void setInvulnerabilityFreezeAccess(Supplier<SpellAction> linkSupplier,
			Consumer<SpellAction> linkUpdater) {
		this.invulnerabilityFreezeSupplier = linkSupplier != null ? linkSupplier : () -> null;
		this.invulnerabilityFreezeUpdater = linkUpdater != null ? linkUpdater : action -> {};
	}

	/** Supplies the owning definition type so new nodes can use type-specific safe defaults. */
	public void setCardTypeSupplier(Supplier<SpellCardType> supplier) {
		this.cardTypeSupplier = supplier != null ? supplier : () -> SpellCardType.NORMAL;
	}

	public void refreshCurrentView() {
		viewRefresh.request();
	}

	/** The owning screen calls this before rendering or dispatching the next input event. */
	public void flushPendingView() {
		viewRefresh.flush();
	}

	private void rebuildCurrentView() {
		clearWidgets();
		editingFixedDirInner = false;
		if (typeSelectorMode) {
			buildTypeSelectorRows();
		} else if (currentAction != null) {
			buildActionRows(currentAction);
		}
		scrollOffset = Math.max(0, Math.min(scrollOffset, getContentMaxScroll()));
		layoutWidgets();
	}

	private void clearWidgets() {
		if (commandSuggestions != null) commandSuggestions.hide();
		commandSuggestions = null;
		commandEditBox = null;
		soundEditBox = null;
		spellTitleImageEditBox = null;
		closeCatalogPicker();
		closeExprCompletion();
		closeStringCompletion();
		for (var row : rows) {
			removeWidget.accept(row.widget());
		}
		rows.clear();
		exprEditBoxes.clear();
		stringCompletionSuppliers.clear();
		listCompletionTargets.clear();
		folderCompletionTargets.clear();
		catalogTargets.clear();
		modelCatalogTargets.clear();
		completionFolderFunctions.clear();
		completionLabelFunctions.clear();
		expandedCompletionFolders.clear();
		manualCompletionFolders.clear();
		widgetsRegistered = false;
	}

	/**
	 * 取消所有 EditBox 的焦点高亮，但不清除面板内容。
	 * 用于用户点击 viewport 等非编辑区域时移除输入框选中状态。
	 */
	public void unfocusAllEditBoxes() {
		for (var row : rows) {
			if (row.widget() instanceof EditBox eb) {
				EditorTextBoxes.collapseSelection(eb);
				eb.setFocused(false);
			}
		}
	}

	/**
	 * 设置所有已注册 widget 的可见性。用于 Dock Tab 切换时隐藏/显示。
	 */
	public void setAllWidgetsVisible(boolean visible) {
		widgetsVisible = visible;
		if (!visible) closeCatalogPicker();
		for (var row : rows) {
			row.widget().visible = visible && !row.sectionHeader();
		}
	}

	// --- Type selector ---

	private void buildActionRows(SpellAction action) {
		currentDepth = 0;
		// Unwrap DisabledAction to edit the inner action
		if (action instanceof SpellActions.DisabledAction da) {
			addFullWidthButton("\u26A0 DISABLED (press D to enable)", () -> {});
			buildActionRows(da.inner());
			return;
		}
		if (action instanceof FireDanmakuAction fda) {
			buildFireDanmakuRows(fda);
		} else if (action instanceof SpellActions.BrokenAction ba) {
			buildBrokenRows(ba);
		} else if (action instanceof FireLaserAction fla) {
			buildFireLaserRows(fla);
		} else if (action instanceof FireTextDanmakuAction ftda) {
			buildFireTextDanmakuRows(ftda);
		} else if (action instanceof SpellActions.ConditionalAction ca) {
			buildConditionalRows(ca);
		} else if (action instanceof SpellActions.SetVariable sv) {
			buildSetVariableRows(sv);
		} else if (action instanceof SpellActions.AddVariable av) {
			buildAddVariableRows(av);
		} else if (action instanceof EraseEnemyDanmakuAction ee) {
			buildEraseEnemyDanmakuRows(ee);
		} else if (action instanceof SpellActions.PlaySoundAction ps) {
			buildPlaySoundRows(ps);
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction csa) {
			buildCameraShakeRows(csa);
		} else if (action instanceof RunCommandAction rc) {
			buildRunCommandRows(rc);
		} else if (action instanceof ShowSpellTitleAction sta) {
			buildShowSpellTitleRows(sta);
		} else if (action instanceof ShowSpellCardAction sca) {
			buildShowSpellCardRows(sca);
		} else if (action instanceof SetSpellCircleAction sca) {
			buildSetSpellCircleRows(sca);
		} else if (action instanceof SetSpellHealthAction sha) {
			buildSetSpellHealthRows(sha);
		} else if (action instanceof SpellActions.ForcePhase fp) {
			buildForcePhaseRows(fp);
		} else if (action instanceof SpellActions.ForceSpell fs) {
			buildForceSpellRows(fs);
		} else if (action instanceof SpellActions.FireSpell fs) {
			buildFireSpellRows(fs);
		} else if (action instanceof SpellActions.RepeatAction ra) {
			buildRepeatRows(ra);
		} else if (action instanceof TrackActions.Track node) {
			addStringRow(trackLabel("name"), node.name(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Track) old;
						return new TrackActions.Track(value, a.duration(), a.requiresTarget(), a.body());
					}));
			addNumberRow(trackLabel("duration"), node.duration(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Track) old;
						return new TrackActions.Track(a.name(), value, a.requiresTarget(), a.body());
					}));
			addBoolRow(trackLabel("requires_target"), node.requiresTarget(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Track) old;
						return new TrackActions.Track(a.name(), a.duration(), value, a.body());
					}));
		} else if (action instanceof TrackActions.Start node) {
			addStringRow(trackLabel("name"), node.name(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Start) old;
						return new TrackActions.Start(value, a.minCycles(), a.maxCycles(), a.overlap());
					}));
			addNumberRow(trackLabel("min_cycles"), node.minCycles(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Start) old;
						return new TrackActions.Start(a.name(), value, a.maxCycles(), a.overlap());
					}));
			addNumberRow(trackLabel("max_cycles"), node.maxCycles(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Start) old;
						return new TrackActions.Start(a.name(), a.minCycles(), value, a.overlap());
					}));
			addBoolRow(trackLabel("overlap"), node.overlap(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Start) old;
						return new TrackActions.Start(a.name(), a.minCycles(), a.maxCycles(), value);
					}));
		} else if (action instanceof TrackActions.Vector node) {
			addStringRow(trackLabel("out"), node.out(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(value, a.operation(), a.source(), a.other(), a.x(), a.y(), a.z(), a.scale());
					}));
			addChoiceRow(trackLabel("operation"), List.of(TrackActions.Operation.values()), node.operation(), value -> trackLabel(value.getSerializedName()), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), value, a.source(), a.other(), a.x(), a.y(), a.z(), a.scale());
					}));
			addStringRow(trackLabel("source"), node.source(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), value, a.other(), a.x(), a.y(), a.z(), a.scale());
					}));
			addStringRow(trackLabel("other"), node.other(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), a.source(), value, a.x(), a.y(), a.z(), a.scale());
					}));
			addNumberRow(trackLabel("x"), node.x(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), a.source(), a.other(), value, a.y(), a.z(), a.scale());
					}));
			addNumberRow(trackLabel("y"), node.y(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), a.source(), a.other(), a.x(), value, a.z(), a.scale());
					}));
			addNumberRow(trackLabel("z"), node.z(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), a.source(), a.other(), a.x(), a.y(), value, a.scale());
					}));
			addNumberRow(trackLabel("scale"), node.scale(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Vector) old;
						return new TrackActions.Vector(a.out(), a.operation(), a.source(), a.other(), a.x(), a.y(), a.z(), value);
					}));
		} else if (action instanceof TrackActions.Velocity node) {
			addStringRow(trackLabel("direction"), node.direction(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Velocity) old;
						return new TrackActions.Velocity(value, a.speed());
					}));
			addNumberRow(trackLabel("speed"), node.speed(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Velocity) old;
						return new TrackActions.Velocity(a.direction(), value);
					}));
		} else if (action instanceof TrackActions.Bullet node) {
			addChoiceRow(trackLabel("bullet"), List.of(YHDanmaku.Bullet.values()), node.bullet(),
					value -> value.name().toLowerCase(java.util.Locale.ROOT), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(value, a.palette(), a.selection(), a.index(), a.life(), a.position(), a.velocity(), a.acceleration());
					}));
			addStringRow(trackLabel("palette"), node.palette(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), value, a.selection(), a.index(), a.life(), a.position(), a.velocity(), a.acceleration());
					}));
			addChoiceRow(trackLabel("selection"), List.of(TrackActions.Selection.values()), node.selection(), value -> trackLabel(value.getSerializedName()), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), value, a.index(), a.life(), a.position(), a.velocity(), a.acceleration());
					}));
			addNumberRow(trackLabel("index"), node.index(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), a.selection(), value, a.life(), a.position(), a.velocity(), a.acceleration());
					}));
			addNumberRow(trackLabel("life"), node.life(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), a.selection(), a.index(), value, a.position(), a.velocity(), a.acceleration());
					}));
			addStringRow(trackLabel("position"), node.position(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), a.selection(), a.index(), a.life(), value, a.velocity(), a.acceleration());
					}));
			addStringRow(trackLabel("velocity"), node.velocity(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), a.selection(), a.index(), a.life(), a.position(), value, a.acceleration());
					}));
			addStringRow(trackLabel("acceleration"), node.acceleration(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Bullet) old;
						return new TrackActions.Bullet(a.bullet(), a.palette(), a.selection(), a.index(), a.life(), a.position(), a.velocity(), value);
					}));
		} else if (action instanceof TrackActions.Laser node) {
			addStringRow(trackLabel("palette"), node.palette(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(value, a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addChoiceRow(trackLabel("selection"), List.of(TrackActions.Selection.values()), node.selection(), value -> trackLabel(value.getSerializedName()), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), value, a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("index"), node.index(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), value, a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("life"), node.life(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), value, a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("length"), node.length(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), value, a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addStringRow(trackLabel("position"), node.position(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), value, a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addStringRow(trackLabel("direction"), node.direction(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), value, a.attachment(), a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addChoiceRow(trackLabel("attachment"), List.of(TrackActions.Attachment.values()), node.attachment(), value -> trackLabel(value.getSerializedName()), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), value, a.warning(), a.fadeIn(), a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("warning"), node.warning(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), value, a.fadeIn(), a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("fade_in"), node.fadeIn(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), value, a.active(), a.fadeOut());
					}));
			addNumberRow(trackLabel("active"), node.active(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), value, a.fadeOut());
					}));
			addNumberRow(trackLabel("fade_out"), node.fadeOut(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Laser) old;
						return new TrackActions.Laser(a.palette(), a.selection(), a.index(), a.life(), a.length(), a.position(), a.direction(), a.attachment(), a.warning(), a.fadeIn(), a.active(), value);
					}));
		} else if (action instanceof TrackActions.Orbit node) {
			addStringRow(trackLabel("direction"), node.direction(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(value, a.radius(), a.speed(), a.turn(), a.delay(), a.lifetime(), a.randomSign(), a.body());
					}));
			addNumberRow(trackLabel("radius"), node.radius(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), value, a.speed(), a.turn(), a.delay(), a.lifetime(), a.randomSign(), a.body());
					}));
			addNumberRow(trackLabel("speed"), node.speed(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), a.radius(), value, a.turn(), a.delay(), a.lifetime(), a.randomSign(), a.body());
					}));
			addNumberRow(trackLabel("turn"), node.turn(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), a.radius(), a.speed(), value, a.delay(), a.lifetime(), a.randomSign(), a.body());
					}));
			addNumberRow(trackLabel("delay"), node.delay(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), a.radius(), a.speed(), a.turn(), value, a.lifetime(), a.randomSign(), a.body());
					}));
			addNumberRow(trackLabel("lifetime"), node.lifetime(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), a.radius(), a.speed(), a.turn(), a.delay(), value, a.randomSign(), a.body());
					}));
			addBoolRow(trackLabel("random_sign"), node.randomSign(), value ->
					notifySimple(old -> {
						var a = (TrackActions.Orbit) old;
						return new TrackActions.Orbit(a.direction(), a.radius(), a.speed(), a.turn(), a.delay(), a.lifetime(), value, a.body());
					}));
		} else if (action instanceof MarisaPatternAction marisa) {
			String key = "youkaishomecoming.spell_editor.action.marisa_pattern.";
			addChoiceRow(SpellEditorLocalization.text(key + "pattern"), List.of(MarisaPatternAction.Pattern.values()),
					marisa.pattern(), value -> SpellEditorLocalization.text(key + value.getSerializedName()),
					value -> notifySimple(old -> new MarisaPatternAction(value)));
		} else if (action instanceof PerformanceExemptAction exempt) {
			addIntRow("Actions", exempt.body().size(), value -> {});
			rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
					"youkaishomecoming.spell_editor.performance_exempt.help")));
		} else if (action instanceof DelayAction da) {
			buildDelayRows(da);
		} else if (action instanceof TeleportAction ta) {
			buildTeleportRows(ta);
		} else if (action instanceof SpawnShooterAction ssa) {
			buildSpawnShooterRows(ssa);
		} else if (action instanceof BurstAction ba) {
			buildBurstRows(ba);
		} else if (action instanceof SpellActions.SequenceAction sa) {
			buildSequenceRows(sa);
		} else if (action instanceof ConfineTargetAction cta) {
			buildConfineTargetRows(cta);
		} else if (action instanceof SetEntityNbtAction sefa) {
			buildSetEntityNbtRows(sefa);
		} else if (action instanceof SetDanmakuProtectionAction protection) {
			addNumberRow(Component.translatable("youkaishomecoming.spell_editor.danmaku_protection.duration").getString(), protection.duration(), value ->
					notifySimple(old -> new SetDanmakuProtectionAction(value)));
			rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
					"youkaishomecoming.spell_editor.danmaku_protection.help")));
		} else if (action instanceof SetInvulnerableAction invulnerable) {
			addNumberRow(spellInvulnerabilityLabel("duration"), invulnerable.duration(), value ->
					notifySimple(old -> new SetInvulnerableAction(value)));
			rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
					"youkaishomecoming.spell_editor.invulnerable.help")));
			if (InvulnerabilityFreezeLinks.isOwner(currentAction)) buildInvulnerabilityFreezeRows(invulnerable);
		} else if (action instanceof FreezeOnTickAction freeze) {
			addNumberRow(spellFreezeLabel("duration"), freeze.duration(), value ->
					notifySimple(old -> new FreezeOnTickAction(value)));
			rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
					"youkaishomecoming.spell_editor.freeze_on_tick.help")));
		} else if (action instanceof YsmRenderAction yra) {
			buildYsmRenderRows(yra);
		} else if (action instanceof TeleportRandomAction tra) {
			buildTeleportRandomRows(tra);
		} else if (action instanceof CasterMovesAction cma) {
			buildCasterMovesRows(cma);
		} else if (action instanceof BounceAction ba) {
			buildBounceActionRows(ba);
		} else if (action instanceof HoldSourceAction hsa) {
			buildHoldSourceRows(hsa);
		}
	}

	/**
	 * 动作类型选择器的分组。27 个类型平铺成一长列很难扫读，收拢成可折叠文件夹后
	 * 常用的发射与流程默认展开，其余按需展开。
	 *
	 * <p>分组顺序即显示顺序；组名同时是 {@link #collapsedSections} 的键，
	 * 因此不能与属性面板里的分区标题重名（Pattern / Mover / Origin / Advanced / Group Rotation）。
	 */
	private record TypeGroup(String label, List<String> types) {
	}

	private static TypeGroup group(String label, String... types) {
		return new TypeGroup(label, List.of(types));
	}

	private static final List<TypeGroup> TYPE_GROUPS = List.of(
			group("Fire", "vector_bullet", "vector_laser", "fire_danmaku", "fire_laser", "fire_text_danmaku", "spawn_shooter"),
			group("Flow", "track", "start_track", "end_track", "conditional", "repeat", "delay", "sequence", "burst"),
			group("Variables", "vector_math", "set_variable", "add_variable"),
			group("Field", "clear_screen", "erase_enemy_danmaku"),
			group("Presentation", "play_sound", "camera_shake", "show_spell_title", "show_spell_card", "set_spell_circle", "ysm_render"),
			group("Spell Flow", "force_phase", "force_spell", "fire_spell", "spellcard_init", "set_invulnerable", "set_danmaku_protection", "freeze_on_tick"),
			group("Movement", "teleport", "teleport_random", "caster_moves", "confine_target"),
			group("Hit Control", "bounce_source", "continue_source", "expire_source", "discard_source", "hold_source"),
			group("Privileged", "run_command", "set_entity_nbt", "performance_exempt", "set_velocity", "orbit_emitter", "marisa_pattern"));

	/** 只有前两组默认展开。 */
	private static boolean typeGroupDefaultsApplied = false;

	private static void applyTypeGroupDefaults() {
		if (typeGroupDefaultsApplied) {
			return;
		}
		typeGroupDefaultsApplied = true;
		for (int i = 2; i < TYPE_GROUPS.size(); i++) {
			collapsedSections.add(TYPE_GROUPS.get(i).label());
		}
	}

	private void buildTypeSelectorRows() {
		applyTypeGroupDefaults();
		currentDepth = 0;
		List<ActionFavoriteStore.Favorite> favorites = favoritesSupplier.get();
		if (!favorites.isEmpty()) {
			String folder = Component.translatable("youkaishomecoming.spell_editor.favorites").getString();
			addSectionHeader(folder);
			if (!isSectionCollapsed(folder)) {
				for (var favorite : favorites) addFavoriteButton(favorite);
			}
		}
		for (TypeGroup group : TYPE_GROUPS) {
			addSectionHeader(group.label());
			if (isSectionCollapsed(group.label())) {
				continue;
			}
			for (String type : group.types()) {
				if (currentEditorCardType().isNonSpell() && type.equals("spellcard_init")) continue;
				addTypeButton(type);
			}
		}
	}

	private void addFavoriteButton(ActionFavoriteStore.Favorite favorite) {
		String marker;
		try {
			SpellAction action = SpellAction.CODEC.parse(JsonOps.INSTANCE, favorite.action())
					.getOrThrow(false, ignored -> {});
			marker = SpellEditorNodeLabels.actionMarker(action);
		} catch (RuntimeException ignored) {
			// Keep obsolete or damaged presets visible so the user can remove them.
			marker = "[X] ";
		}
		var button = new Button(0, 0, w - PADDING * 2, ROW_HEIGHT - 2,
				Component.literal(marker + favorite.name()), ignored -> viewRefresh.interact(() -> onFavoriteSelected.accept(favorite)), Supplier::get) {
			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int mouseButton) {
				if (mouseButton == 1 && active && visible && isMouseOver(mouseX, mouseY)) {
					viewRefresh.interact(() -> onFavoriteRemoved.accept(favorite));
					return true;
				}
				return super.mouseClicked(mouseX, mouseY, mouseButton);
			}
		};
		button.setTooltip(Tooltip.create(Component.translatable("youkaishomecoming.spell_editor.favorite.hint")));
		rows.add(new EditorRow("", button, true));
	}

	private void addTypeButton(String type) {
		String marker = SpellEditorNodeLabels.actionMarker(createDefaultEditorAction(type));
		addFullWidthButton(marker + SpellEditorLocalization.actionName(type), () -> selectType(type));
	}

	private void selectType(String type) {
		SpellAction action = createDefaultEditorAction(type);
		typeSelectorMode = false;
		if (typeSelectorCallback != null) {
			typeSelectorCallback.accept(action);
		}
	}

	private SpellAction createDefaultEditorAction(String type) {
		SpellAction action = createDefaultAction(type);
		if (action instanceof FireDanmakuAction danmaku && currentEditorCardType().isNonSpell()) {
			return danmaku.withHitBehaviorEntity(HitBehavior.DISCARD)
					.withHitBehaviorBlock(HitBehavior.DISCARD);
		}
		return action;
	}

	private SpellCardType currentEditorCardType() {
		try {
			SpellCardType type = cardTypeSupplier.get();
			return type == null ? SpellCardType.NORMAL : type;
		} catch (RuntimeException ignored) {
			return SpellCardType.NORMAL;
		}
	}

	public static SpellAction createDefaultAction(String type) {
		return switch (type) {
			case "fire_danmaku" -> new FireDanmakuAction(
					YHDanmaku.Bullet.CIRCLE, ColorProvider.constant(DyeColor.WHITE),
					NumberProvider.constant(8), NumberProvider.constant(0.5),
					NumberProvider.constant(100), NumberProvider.constant(0),
					NumberProvider.constant(360), NumberProvider.constant(0),
					PatternType.RING,
					OriginConfig.caster(), new AimMode.AimModes.Target(),
					Optional.empty(), Optional.empty(), Optional.empty(),
					Optional.empty(), 1);
		case "fire_laser" -> new FireLaserAction(
				YHDanmaku.Laser.LASER, DyeColor.WHITE,
				NumberProvider.constant(60), NumberProvider.constant(80),
				NumberProvider.constant(0), new AimMode.AimModes.Target(),
				OriginConfig.caster(), Optional.empty(), 0, 0, 0);
		case "fire_text_danmaku" -> new FireTextDanmakuAction(
				"言弾", 0xFFFFFFFF, false,
				NumberProvider.constant(100), NumberProvider.constant(dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity.DEFAULT_SIZE),
				NumberProvider.constant(0), NumberProvider.constant(0),
				NumberProvider.constant(0),
				new AimMode.AimModes.Target(), OriginConfig.caster(),
				Optional.empty(), 0, 0, 0, Optional.empty());
		case "conditional" -> new SpellActions.ConditionalAction(
					new SpellConditions.TickInterval(20, 0),
					new ArrayList<>(), new ArrayList<>());
			case "repeat" -> new SpellActions.RepeatAction(
					NumberProvider.constant(8), "i", new ArrayList<>());
			case "set_variable" -> new SpellActions.SetVariable("var", 0);
			case "add_variable" -> new SpellActions.AddVariable("var", 1);
			case "clear_screen" -> new SpellActions.ClearScreen();
			case "erase_enemy_danmaku" -> new EraseEnemyDanmakuAction(NumberProvider.constant(4), false);
		case "play_sound" -> new SpellActions.PlaySoundAction(
					new ResourceLocation("minecraft", "entity.experience_orb.pickup"), 1f, 1f);
		case "camera_shake" -> new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction();
			case "run_command" -> new RunCommandAction(RunCommandAction.Mode.AS_CASTER,
					RunCommandAction.HitContext.DEFAULT, "yhspell stop @s 32");
		case "show_spell_title" -> new ShowSpellTitleAction("", "", 100, 64.0);
		case "show_spell_card" -> ShowSpellCardAction.defaults();
			case "set_spell_circle" -> new SetSpellCircleAction(SetSpellCircleAction.Mode.SET,
					new ResourceLocation("youkaishomecoming", "test_spell"), 1.0f);
			case "spellcard_init" -> new SetSpellHealthAction(SetSpellHealthAction.Mode.SET,
					NumberProvider.constant(50), NumberProvider.constant(100));
			case "force_phase" -> new SpellActions.ForcePhase(
					new ResourceLocation("youkaishomecoming", "main"), true);
			case "force_spell" -> new SpellActions.ForceSpell(
					new ResourceLocation("youkaishomecoming", "main"), true);
			case "fire_spell" -> new SpellActions.FireSpell(
					new ResourceLocation("youkaishomecoming", "main"), Optional.empty(), NumberProvider.constant(1));
			case "delay" -> new DelayAction(20, new ArrayList<>());
			case "performance_exempt" -> new PerformanceExemptAction(new ArrayList<>());
			case "track" -> new TrackActions.Track("volley", NumberProvider.constant(100), false, List.of());
			case "start_track" -> new TrackActions.Start("volley", NumberProvider.constant(1), NumberProvider.constant(1));
			case "end_track" -> new TrackActions.End();
			case "vector_math" -> new TrackActions.Vector("v", TrackActions.Operation.COPY, "forward", "zero", NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(1));
			case "set_velocity" -> new TrackActions.Velocity("aim", NumberProvider.constant(1));
			case "vector_bullet" -> new TrackActions.Bullet(YHDanmaku.Bullet.STAR, "white", TrackActions.Selection.INDEX, NumberProvider.constant(0), NumberProvider.constant(40), "center", "forward", "zero");
			case "vector_laser" -> new TrackActions.Laser("yellow", TrackActions.Selection.INDEX, NumberProvider.constant(0), NumberProvider.constant(60), NumberProvider.constant(80), "center", "aim", TrackActions.Attachment.NONE, NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0));
			case "orbit_emitter" -> new TrackActions.Orbit("aim", new NumberProviders.Variable("mirror_radius"), new NumberProviders.Variable("mirror_speed"), new NumberProviders.Variable("mirror_turn"), NumberProvider.constant(20), NumberProvider.constant(100), true, List.of());
			case "marisa_pattern" -> MarisaPatternAction.BLACK_HOLE;
			case "teleport" -> new TeleportAction(OriginConfig.caster(), true);
			case "spawn_shooter" -> new SpawnShooterAction(40, 4f, 100,
					OriginConfig.caster(),
					NumberProvider.constant(6), NumberProvider.constant(0.12),
					NumberProvider.constant(0), NumberProvider.constant(360), NumberProvider.constant(0),
					PatternType.RING, new AimMode.AimModes.DirectionToTarget(),
					Optional.empty(), Optional.empty(), Optional.empty(),
					Optional.empty(), new ArrayList<>());
		case "burst" -> new BurstAction(3, 5, new ArrayList<>());
		case "sequence" -> new SpellActions.SequenceAction(new ArrayList<>());
		case "confine_target" -> new ConfineTargetAction(32, 1.0);
		case "set_entity_nbt" -> new SetEntityNbtAction(SetEntityNbtAction.Target.CASTER, "{}");
		case "set_invulnerable" -> new SetInvulnerableAction(NumberProvider.constant(
				YHModConfig.COMMON.spellDeclarationInvulnerabilityTicks.get()));
		case "set_danmaku_protection" -> new SetDanmakuProtectionAction(NumberProvider.constant(
				YHModConfig.COMMON.danmakuProtectionDefaultTicks.get()));
		case "freeze_on_tick" -> new FreezeOnTickAction(NumberProvider.constant(
				YHModConfig.COMMON.spellDeclarationInvulnerabilityTicks.get()));
		case "ysm_render" -> YsmRenderAction.empty();
		case "teleport_random" -> new TeleportRandomAction(32, 0.8, 0.4, 16, true, true);
		case "caster_moves" -> new CasterMovesAction(SpellMovementDirective.Mode.RANDOM);
		case "bounce", "bounce_source" -> new BounceAction();
		case "continue_source" -> new ContinueSourceAction();
		case "expire_source" -> new ExpireSourceAction();
		case "discard_source" -> new DiscardSourceAction();
		case "hold_source" -> new HoldSourceAction(20, new ArrayList<>());
		default -> new SpellActions.NoopAction();
		};
	}

	private void buildCasterMovesRows(CasterMovesAction action) {
		addEnumRow("Mode", SpellMovementDirective.Mode.values(), action.mode(), mode ->
				notifySimple(old -> {
					var current = (CasterMovesAction) old;
					return new CasterMovesAction(mode, current.x(), current.y(), current.z());
				}, true));
		if (action.mode() == SpellMovementDirective.Mode.RELATIVE
				|| action.mode() == SpellMovementDirective.Mode.ABSOLUTE) {
			addNumberRow("X", action.x(), v -> notifySimple(old -> {
				var current = (CasterMovesAction) old;
				return new CasterMovesAction(current.mode(), v, current.y(), current.z());
			}));
			addNumberRow("Y", action.y(), v -> notifySimple(old -> {
				var current = (CasterMovesAction) old;
				return new CasterMovesAction(current.mode(), current.x(), v, current.z());
			}));
			addNumberRow("Z", action.z(), v -> notifySimple(old -> {
				var current = (CasterMovesAction) old;
				return new CasterMovesAction(current.mode(), current.x(), current.y(), v);
			}));
		}
	}

	private String customBouncePresetMode = null;

	private void buildBounceActionRows(BounceAction action) {
		addIntRow("Max Bounces", action.maxBounces(), v ->
				notifySimple(old -> ((BounceAction) old).withMaxBounces(v)));

		// Presets: Specular (-1, 1), Bouncy (-0.8, 0.95), Surface Slide (0, 1)
		String preset = "custom";
		if (customBouncePresetMode != null) {
			preset = customBouncePresetMode;
		} else {
			boolean isZeroOffset = Math.abs(action.tangentOffsetX()) < 1e-6 && Math.abs(action.tangentOffsetY()) < 1e-6 && Math.abs(action.tangentOffsetZ()) < 1e-6;
			if (isZeroOffset) {
				if (Math.abs(action.normalFactor() - (-1.0)) < 1e-6 && Math.abs(action.tangentFactor() - 1.0) < 1e-6) preset = "specular";
				else if (Math.abs(action.normalFactor() - (-0.8)) < 1e-6 && Math.abs(action.tangentFactor() - 0.95) < 1e-6) preset = "bouncy";
				else if (Math.abs(action.normalFactor()) < 1e-6 && Math.abs(action.tangentFactor() - 1.0) < 1e-6) preset = "slide";
			}
		}

		addStringOptionRow("Preset",
				new String[]{"specular", "bouncy", "slide", "custom"},
				new String[]{"Specular Reflect", "Bouncy Dampened", "Surface Slide", "Custom"},
				preset,
				p -> {
					customBouncePresetMode = p;
					if ("specular".equals(p)) {
						notifySimple(old -> ((BounceAction) old).withNormalFactor(-1.0).withTangentFactor(1.0)
								.withTangentOffsetX(0.0).withTangentOffsetY(0.0).withTangentOffsetZ(0.0), true);
					} else if ("bouncy".equals(p)) {
						notifySimple(old -> ((BounceAction) old).withNormalFactor(-0.8).withTangentFactor(0.95)
								.withTangentOffsetX(0.0).withTangentOffsetY(0.0).withTangentOffsetZ(0.0), true);
					} else if ("slide".equals(p)) {
						notifySimple(old -> ((BounceAction) old).withNormalFactor(0.0).withTangentFactor(1.0)
								.withTangentOffsetX(0.0).withTangentOffsetY(0.0).withTangentOffsetZ(0.0), true);
					} else if ("custom".equals(p)) {
						notifySimple(old -> old, true);
					}
				});

		addDoubleRow("Normal Factor", action.normalFactor(), v -> {
			customBouncePresetMode = null;
			notifySimple(old -> ((BounceAction) old).withNormalFactor(v));
		});
		addDoubleRow("Tangent Factor", action.tangentFactor(), v -> {
			customBouncePresetMode = null;
			notifySimple(old -> ((BounceAction) old).withTangentFactor(v));
		});

		if ("custom".equals(preset)) {
			addDoubleRow("Tangent Offset X (World)", action.tangentOffsetX(), v -> {
				customBouncePresetMode = null;
				notifySimple(old -> ((BounceAction) old).withTangentOffsetX(v));
			});
			addDoubleRow("Tangent Offset Y (World)", action.tangentOffsetY(), v -> {
				customBouncePresetMode = null;
				notifySimple(old -> ((BounceAction) old).withTangentOffsetY(v));
			});
			addDoubleRow("Tangent Offset Z (World)", action.tangentOffsetZ(), v -> {
				customBouncePresetMode = null;
				notifySimple(old -> ((BounceAction) old).withTangentOffsetZ(v));
			});
		}

		addBooleanRow("Reset Speed", action.outputSpeed().isPresent(), enable -> {
			notifySimple(old -> ((BounceAction) old).withOutputSpeed(enable ? Optional.of(0.8) : Optional.empty()), true);
		});
		if (action.outputSpeed().isPresent()) {
			addDoubleRow("  New Speed", action.outputSpeed().get(), v ->
					notifySimple(old -> ((BounceAction) old).withOutputSpeed(Optional.of(v))));
		}

		addBoolRow("Retarget", action.retarget(), v ->
				notifySimple(old -> ((BounceAction) old).withRetarget(v), true));
	}

	private void buildHoldSourceRows(HoldSourceAction action) {
		addNumberRow("Duration", action.duration(), v ->
				notifySimple(old -> ((HoldSourceAction) old).withDuration(v)));
	}

	// --- FireDanmaku rows ---

	/**
	 * 抢救出来的坏节点。原文只读展示，不提供逐字段编辑 —— 我们本来就没能理解它。
	 * 用户可以看清是哪一段坏了，然后就地换成一个正常类型或直接删除。
	 */
	private void buildBrokenRows(SpellActions.BrokenAction action) {
		addFullWidthButton("⚠ BROKEN NODE (not executed, blocks certify/export)", () -> {});
		addTextDisplayRow("Type", action.originalType());
		addTextDisplayRow("Error", action.error());
		addTextDisplayRow("Raw", action.rawJson());
		addFullWidthButton("[Replace with another type]", () -> {
			int index = actionIndex;
			showTypeSelector(replacement -> {
				onActionChanged.accept(replacement);
				setAction(replacement, index);
			});
		});
	}

	/** 只读文本行：值本身就是内容，超宽时按面板宽度截断。 */
	private void addTextDisplayRow(String label, String value) {
		String shown = value == null ? "" : value.replace('\n', ' ');
		var text = newEditorEditBox(label, w - LABEL_WIDTH - PADDING * 3);
		text.setMaxLength(Math.max(256, shown.length()));
		text.setValue(shown);
		text.setCursorPosition(0);
		text.setEditable(false);
		text.setBordered(false);
		text.setTextColorUneditable(0xFFBBBBBB);
		rows.add(new EditorRow(label, text, false));
	}

	private void buildFireDanmakuRows(FireDanmakuAction a) {
		// Compute mover override state
		var overrides = MoverOverrideResolver.resolve(a.mover());

		// === Base group (always visible) ===
		addBulletProviderRows(a);
		addColorProviderRows(a);
		addColorAnimationRows(a);

		addNumberRow("Count", a.count(), v ->
				notifyDanmaku(old -> old.withCount(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Speed", a.speed(), v ->
				notifyDanmaku(old -> old.withSpeed(v), false), MoverOverrideResolver.isLabelOverridden("Speed", overrides), EvaluationTiming.SNAPSHOT);

		addNumberRow("Lifetime", a.lifetime(), v ->
				notifyDanmaku(old -> old.withLifetime(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Base Scale", a.size(), v ->
				notifyDanmaku(old -> old.withSize(v), false), EvaluationTiming.PROJECTILE_TICK);

		buildYsmProjectileRows(a);

		// === Pattern group ===
		addSectionHeader("Pattern");
		if (!isSectionCollapsed("Pattern")) {
			currentDepth++;
			addNumberRow("Angle", a.angleOffset(), v ->
					notifyDanmaku(old -> old.withAngleOffset(v), false), EvaluationTiming.SNAPSHOT);

			addNumberRow("Spread", a.spread(), v ->
					notifyDanmaku(old -> old.withSpread(v), false), EvaluationTiming.SNAPSHOT);

			addNumberRow("Elevation", a.elevation(), v ->
					notifyDanmaku(old -> old.withElevation(v), false), EvaluationTiming.SNAPSHOT);

			addEnumRow("Pattern", PatternType.values(), a.pattern(), v ->
					notifyDanmaku(old -> old.withPattern(v)));
			if (a.pattern() == PatternType.SPHERE) {
				addBoolRow("Random Axis", a.randomAxis(), v ->
						notifyDanmaku(old -> old.withRandomAxis(v)));
			}

			if (a.pattern() == PatternType.NESTED_RING || a.pattern() == PatternType.GRID) {
				String label = switch (a.pattern()) {
					case GRID -> "Cols";
					default -> "Outer Cnt";
				};
				NumberProvider outerProv = a.outerCount().orElse(NumberProvider.constant(1));
				addNumberRow(label, outerProv, v ->
						notifyDanmaku(old -> old.withOuterCount(Optional.of(v)), false), EvaluationTiming.SNAPSHOT);
			}

			// AimMode dropdown
			String currentAim = getAimModeType(a.aimMode());
			addStringCycleRow("Aim Mode", AIM_MODE_TYPES, currentAim, newType -> {
				AimMode newMode = createDefaultAimMode(newType);
				notifyDanmaku(old -> old.withAimMode(newMode));
			});

			// Tilt angle
			if (a.pattern() == PatternType.NESTED_RING) {
				NumberProvider tiltProv = a.tiltAngle().orElse(NumberProvider.constant(0));
				addNumberRow("Axis Tilt", tiltProv, v ->
						notifyDanmaku(old -> old.withTiltAngle(Optional.of(v)), false), EvaluationTiming.SNAPSHOT);
			} else if (a.tiltAngle().isPresent()) {
				addNumberRow("Tilt Angle", a.tiltAngle().get(), v ->
						notifyDanmaku(old -> old.withTiltAngle(Optional.of(v)), false), EvaluationTiming.SNAPSHOT);
				addFullWidthButton("[Remove Tilt]", () ->
						notifyDanmaku(old -> old.withTiltAngle(Optional.empty())));
			} else {
				addFullWidthButton("[+ Tilt Angle]", () ->
						notifyDanmaku(old -> old.withTiltAngle(Optional.of(NumberProvider.constant(0)))));
			}
			currentDepth--;
		}

		// === Group Rotation (applied AFTER origin.rotation and tilt_angle, as an outer transform) ===
		addSectionHeader("Group Rotation (post-origin/tilt)");
		if (!isSectionCollapsed("Group Rotation (post-origin/tilt)")) {
			currentDepth++;
			if (a.groupRotation().isPresent()) {
				var gr = a.groupRotation().get();
				addNumberRow("Rot X", gr.rotX(), v ->
						notifyDanmaku(old -> old.withGroupRotation(Optional.of(new GroupRotation(v,
								old.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
								old.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0))))), false));
				addNumberRow("Rot Y", gr.rotY(), v ->
						notifyDanmaku(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								old.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
								v,
								old.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0))))), false));
				addNumberRow("Rot Z", gr.rotZ(), v ->
						notifyDanmaku(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								old.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
								old.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
								v))), false));
				addFullWidthButton("[Remove Group Rotation]", () ->
						notifyDanmaku(old -> old.withGroupRotation(Optional.empty())));
			} else {
				addFullWidthButton("[+ Group Rotation]", () ->
						notifyDanmaku(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0))))));
			}
			currentDepth--;
		}

		// === Origin group ===
		addSectionHeader("Origin");
		if (!isSectionCollapsed("Origin")) {
			currentDepth++;
			addEnumSubsetRow("Origin", OriginConfig.OriginMode.editorValues(), a.origin().mode(), v -> {
				notifyDanmaku(old -> {
					var current = old.origin();
					return old.withOrigin(ActionEditorValueUpdates.withOriginMode(current, v));
				});
			});
			buildOriginOffsetRows(a.origin(), newOrigin -> notifyDanmaku(old -> old.withOrigin(newOrigin), false), overrides);
			currentDepth--;
		}

		// === Mover group ===
		addSectionHeader("Mover");
		if (!isSectionCollapsed("Mover")) {
			currentDepth++;
			buildMoverRows(a.mover(),
					newMover -> notifyDanmaku(old -> old.withMover(newMover)),
					newMover -> notifyDanmaku(old -> old.withMover(newMover), false));
			currentDepth--;
		}

		// === Advanced group ===
		addSectionHeader("Advanced");
		if (!isSectionCollapsed("Advanced")) {
			currentDepth++;
			// Trail interval (only show if onTrail is used)
			if (a.onTrail().isPresent()) {
				addIntRow("Trail Intv", a.trailInterval(), v ->
						notifyDanmaku(old -> old.withTrailInterval(v), false));
			}

			// Hit behavior: separate entity/block controls
			addEnumRow("Hit Entity", HitBehavior.values(), a.hitBehaviorEntity(), v ->
					notifyDanmaku(old -> old.withHitBehaviorEntity(v)));
			addEnumRow("Hit Block", HitBehavior.values(), a.hitBehaviorBlock(), v ->
					notifyDanmaku(old -> old.withHitBehaviorBlock(v)));

			// Damage type override
			if (a.damageType().isPresent()) {
				addEnumRow("Dmg Type", dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.values(),
						a.damageType().get(), v ->
						notifyDanmaku(old -> old.withDamageType(Optional.of(v))));
				addFullWidthButton("[- Remove Dmg Type]", () ->
						notifyDanmaku(old -> old.withDamageType(Optional.empty())));
			} else {
				addFullWidthButton("[+ Damage Type]", () ->
						notifyDanmaku(old -> old.withDamageType(Optional.of(
								dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.ABYSSAL))));
			}
			currentDepth--;
		}
	}

	/** Action-scoped YSM projectile presentation controls. */
	private void buildYsmProjectileRows(FireDanmakuAction action) {
		// Any YH bullet may opt into the YSM projectile renderer. The selected
		// bullet's normal renderer remains the automatic fallback.
		if (action.ysmProjectile().isEmpty()) {
			addSectionHeader(ysmLabel("action.ysm_projectile"));
			if (isSectionCollapsed(ysmLabel("action.ysm_projectile"))) return;
			currentDepth++;
			addButtonRow(ysmLabel("action.ysm_projectile.enable"), () -> {
				String model = ysmPreviewModel.get();
				if (model.isBlank()) model = YsmModelCatalogBridge.modelIds().stream().findFirst().orElse("");
				String selectedModel = model;
				notifyDanmaku(old -> old.withYsmProjectile(Optional.of(new YsmProjectileConfig(
						YsmProjectileConfig.ModelSource.FIXED, selectedModel, 1.0f, 8,
						YsmProjectileConfig.Fallback.YH, false))));
			});
			currentDepth--;
			return;
		}
		addSectionHeader(ysmLabel("action.ysm_projectile"));
		if (isSectionCollapsed(ysmLabel("action.ysm_projectile"))) return;
		currentDepth++;
		YsmProjectileConfig config = action.ysmProjectile().get();
		// The supplier is evaluated when the arrow is opened, so a resource-pack
		// reload immediately changes the available model choices.
		addYsmProjectileModelRow(YsmModelCatalogBridge.modelReference(config.model()), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withReference(value))), false));
		addYsmAnimationRows(config, update -> notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile().map(update))));
		addFloatRow(ysmLabel("action.ysm_projectile.model_scale"), config.modelScale(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withModelScale(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_forward"), config.offsetForward(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withOffsets(value, current.offsetRight(), current.offsetUp()))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_right"), config.offsetRight(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withOffsets(current.offsetForward(), value, current.offsetUp()))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_up"), config.offsetUp(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withOffsets(current.offsetForward(), current.offsetRight(), value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.pitch_offset"), config.pitchOffset(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withPitchOffset(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.yaw_offset"), config.yawOffset(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withYawOffset(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.tilt_offset"), config.tiltOffset(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withTiltOffset(value))), false));
		addIntRow(ysmLabel("action.ysm_projectile.max_instances"), config.maxInstances(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withMaxInstances(value))), false));
		addBoolRow(ysmLabel("action.ysm_projectile.acknowledge_cost"), config.acknowledgeCost(), value ->
				notifyDanmaku(old -> old.withYsmProjectile(old.ysmProjectile()
					.map(current -> current.withAcknowledgeCost(value)))));
		addTextDisplayRow(ysmLabel("action.ysm_projectile.fallback"), ysmLabel("action.ysm_projectile.fallback_yh"));
		addTextDisplayRow(ysmLabel("action.ysm_projectile.model_source"), ysmLabel("action.ysm_projectile.source_fixed"));
		addButtonRow(ysmLabel("action.ysm_projectile.remove"), () ->
				notifyDanmaku(old -> old.withYsmProjectile(Optional.empty())));
		currentDepth--;
	}

	/** Action-scoped YSM projectile controls for lasers. A laser keeps its YH
	 * continuous beam and renders this optional model at the beam origin. */
	private void buildYsmProjectileRows(FireLaserAction action) {
		addSectionHeader(ysmLabel("action.ysm_projectile"));
		if (isSectionCollapsed(ysmLabel("action.ysm_projectile"))) return;
		currentDepth++;
		if (action.ysmProjectile().isEmpty()) {
			addButtonRow(ysmLabel("action.ysm_projectile.enable"), () -> {
				String model = ysmPreviewModel.get();
				if (model.isBlank()) model = YsmModelCatalogBridge.modelIds().stream().findFirst().orElse("");
				String selectedModel = model;
				notifyLaser(old -> old.withYsmProjectile(Optional.of(new YsmProjectileConfig(
						YsmProjectileConfig.ModelSource.FIXED, selectedModel, 1.0f, 8,
						YsmProjectileConfig.Fallback.YH, false))));
			});
			currentDepth--;
			return;
		}
		YsmProjectileConfig config = action.ysmProjectile().get();
		addYsmProjectileModelRow(YsmModelCatalogBridge.modelReference(config.model()), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withReference(value))), false));
		addYsmAnimationRows(config, update -> notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile().map(update))));
		addFloatRow(ysmLabel("action.ysm_projectile.model_scale"), config.modelScale(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withModelScale(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_forward"), config.offsetForward(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withOffsets(value, current.offsetRight(), current.offsetUp()))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_right"), config.offsetRight(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withOffsets(current.offsetForward(), value, current.offsetUp()))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.offset_up"), config.offsetUp(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withOffsets(current.offsetForward(), current.offsetRight(), value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.pitch_offset"), config.pitchOffset(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withPitchOffset(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.yaw_offset"), config.yawOffset(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withYawOffset(value))), false));
		addFloatRow(ysmLabel("action.ysm_projectile.tilt_offset"), config.tiltOffset(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withTiltOffset(value))), false));
		addIntRow(ysmLabel("action.ysm_projectile.max_instances"), config.maxInstances(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withMaxInstances(value))), false));
		addBoolRow(ysmLabel("action.ysm_projectile.acknowledge_cost"), config.acknowledgeCost(), value ->
				notifyLaser(old -> old.withYsmProjectile(old.ysmProjectile()
						.map(current -> current.withAcknowledgeCost(value)))));
		addTextDisplayRow(ysmLabel("action.ysm_projectile.fallback"), ysmLabel("action.ysm_projectile.fallback_yh"));
		addTextDisplayRow(ysmLabel("action.ysm_projectile.model_source"), ysmLabel("action.ysm_projectile.source_fixed"));
		addButtonRow(ysmLabel("action.ysm_projectile.remove"), () -> notifyLaser(old -> old.withYsmProjectile(Optional.empty())));
		currentDepth--;
	}

	private void addColorAnimationRows(FireDanmakuAction a) {
		String mode = a.colorAnimation().map(DanmakuColorAnimation::type).orElse("none");
		addStringOptionRow("Color Anim",
				new String[]{"none", "hue_cycle"},
				new String[]{"None", "Hue Cycle"},
				mode,
				next -> notifyDanmaku(old -> old.withColorAnimation(
						"hue_cycle".equals(next) ? Optional.of(DanmakuColorAnimation.hueCycle()) : Optional.empty()), true));
		if (a.colorAnimation().orElse(null) instanceof DanmakuColorAnimation.HueCycle hue) {
			addNumberRow("Hue Period", hue.period(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHuePeriod(current, v)));
					}, false));
			addNumberRow("Hue Offset", hue.hueOffset(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHueOffset(current, v)));
					}, false));
			addNumberRow("Index Step", hue.indexStep(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHueIndexStep(current, v)));
					}, false));
			addNumberRow("Saturation", hue.saturation(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHueSaturation(current, v)));
					}, false));
			addNumberRow("Brightness", hue.brightness(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHueBrightness(current, v)));
					}, false));
			addNumberRow("Alpha", hue.alpha(), v ->
					notifyDanmaku(old -> {
						var current = currentHueCycle(old, hue);
						return old.withColorAnimation(Optional.of(ActionEditorValueUpdates.withHueAlpha(current, v)));
					}, false));
		}
	}

	private static DanmakuColorAnimation.HueCycle currentHueCycle(
			FireDanmakuAction action, DanmakuColorAnimation.HueCycle fallback) {
		return action.colorAnimation().orElse(null) instanceof DanmakuColorAnimation.HueCycle current
				? current : fallback;
	}

	private void addBulletProviderRows(FireDanmakuAction a) {
		BulletProvider provider = a.bulletType();
		String mode = provider instanceof BulletProvider.Indexed ? "indexed" :
				provider instanceof BulletProvider.RandomChoice ? "random_choice" : "constant";
		addStringOptionRow("Bullet Mode",
				new String[]{"constant", "indexed", "random_choice"},
				new String[]{"Constant", "Indexed", "Random"},
				mode,
				next -> notifyDanmaku(old -> {
					BulletProvider current = old.bulletType();
					return old.withBulletProvider(createBulletProvider(next, current, firstBullet(current)));
				}, true));
		if (provider instanceof BulletProvider.Constant bc) {
			addBulletRow(bc.bullet(), v -> notifyDanmaku(old -> old.withBulletType(v)));
		} else if (provider instanceof BulletProvider.Indexed indexed) {
			addNumberRow("Bullet Index", indexed.index(), v ->
					notifyDanmaku(old -> {
						List<YHDanmaku.Bullet> palette = old.bulletType() instanceof BulletProvider.Indexed cur ?
								cur.palette() : indexed.palette();
						return old.withBulletProvider(new BulletProvider.Indexed(v, palette));
					}, false));
			addListSuggestStringRow("Bullet List", formatBulletList(indexed.palette()), ActionEditorPanel::bulletListOptions, v -> {
				var parsed = parseBulletList(v);
				if (!parsed.isEmpty()) {
					notifyDanmaku(old -> {
						NumberProvider index = old.bulletType() instanceof BulletProvider.Indexed cur ?
								cur.index() : indexed.index();
						return old.withBulletProvider(new BulletProvider.Indexed(index, parsed));
					}, false);
				}
			});
		} else if (provider instanceof BulletProvider.RandomChoice random) {
			addListSuggestStringRow("Bullet List", formatBulletList(random.palette()), ActionEditorPanel::bulletListOptions, v -> {
				var parsed = parseBulletList(v);
				if (!parsed.isEmpty()) {
					notifyDanmaku(old -> old.withBulletProvider(new BulletProvider.RandomChoice(parsed)), false);
				}
			});
		}
	}

	private void addColorProviderRows(FireDanmakuAction a) {
		ColorProvider provider = a.color();
		String mode = provider instanceof ColorProvider.Indexed ? "indexed" :
				provider instanceof ColorProvider.ByVariable ? "by_variable" :
						provider instanceof ColorProvider.Cycle ? "cycle" :
								provider instanceof ColorProvider.RandomChoice ? "random_choice" :
										provider instanceof ColorProvider.SourceColor ? "source_color" : "constant";
		addStringOptionRow("Color Mode",
				new String[]{"constant", "indexed", "by_variable", "cycle", "random_choice", "source_color"},
				new String[]{"Constant", "Indexed", "Variable", "Cycle", "Random", "Source Color"},
				mode,
				next -> notifyDanmaku(old -> {
					ColorProvider current = old.color();
					return old.withColor(createColorProvider(next, current, firstColor(current)));
				}, true));
		if (provider instanceof ColorProvider.Constant cc) {
			addSuggestStringRow("Color", cc.color().format(), ActionEditorPanel::colorListOptions, v ->
					DanmakuColor.parse(v).ifPresent(color ->
							notifyDanmaku(old -> old.withColor(ColorProvider.constant(color)))));
		} else if (provider instanceof ColorProvider.Indexed indexed) {
			addNumberRow("Color Index", indexed.index(), v ->
					notifyDanmaku(old -> {
						List<DanmakuColor> palette = old.color() instanceof ColorProvider.Indexed cur ?
								cur.palette() : indexed.palette();
						return old.withColor(new ColorProvider.Indexed(v, palette));
					}, false));
			addColorPaletteRow(indexed.palette(), list ->
					notifyDanmaku(old -> {
						NumberProvider index = old.color() instanceof ColorProvider.Indexed cur ?
								cur.index() : indexed.index();
						return old.withColor(new ColorProvider.Indexed(index, list));
					}, false));
		} else if (provider instanceof ColorProvider.ByVariable variable) {
			addStringRow("Color Var", variable.key(), v ->
					notifyDanmaku(old -> {
						List<DanmakuColor> palette = old.color() instanceof ColorProvider.ByVariable cur ?
								cur.palette() : variable.palette();
						return old.withColor(new ColorProvider.ByVariable(v, palette));
					}, true));
			addColorPaletteRow(variable.palette(), list ->
					notifyDanmaku(old -> {
						String key = old.color() instanceof ColorProvider.ByVariable cur ?
								cur.key() : variable.key();
						return old.withColor(new ColorProvider.ByVariable(key, list));
					}, false));
		} else if (provider instanceof ColorProvider.Cycle cycle) {
			addIntRow("Color Interval", cycle.interval(), v ->
					notifyDanmaku(old -> {
						List<DanmakuColor> palette = old.color() instanceof ColorProvider.Cycle cur ?
								cur.palette() : cycle.palette();
						return old.withColor(new ColorProvider.Cycle(palette, Math.max(1, v)));
					}, false));
			addColorPaletteRow(cycle.palette(), list ->
					notifyDanmaku(old -> {
						int interval = old.color() instanceof ColorProvider.Cycle cur ?
								cur.interval() : cycle.interval();
						return old.withColor(new ColorProvider.Cycle(list, interval));
					}, false));
		} else if (provider instanceof ColorProvider.RandomChoice random) {
			addColorPaletteRow(random.palette(), list ->
					notifyDanmaku(old -> old.withColor(new ColorProvider.RandomChoice(list)), false));
		}
	}

	private void addColorPaletteRow(List<DanmakuColor> palette, Consumer<List<DanmakuColor>> onChange) {
		addListSuggestStringRow("Color List", formatColorList(palette), ActionEditorPanel::colorListOptions, v -> {
			var parsed = parseColorList(v);
			if (!parsed.isEmpty()) {
				onChange.accept(parsed);
			}
		});
	}

	private BulletProvider createBulletProvider(String mode, BulletProvider old, YHDanmaku.Bullet fallback) {
		List<YHDanmaku.Bullet> palette = bulletPalette(old, fallback);
		return switch (mode) {
			case "indexed" -> old instanceof BulletProvider.Indexed indexed ? indexed :
					new BulletProvider.Indexed(NumberProvider.constant(0), palette);
			case "random_choice" -> old instanceof BulletProvider.RandomChoice random ? random :
					new BulletProvider.RandomChoice(palette);
			default -> BulletProvider.constant(fallback);
		};
	}

	private ColorProvider createColorProvider(String mode, ColorProvider old, DanmakuColor fallback) {
		List<DanmakuColor> palette = colorPalette(old, fallback);
		return switch (mode) {
			case "indexed" -> old instanceof ColorProvider.Indexed indexed ? indexed :
					new ColorProvider.Indexed(NumberProvider.constant(0), palette);
			case "by_variable" -> old instanceof ColorProvider.ByVariable variable ? variable :
					new ColorProvider.ByVariable("i", palette);
			case "cycle" -> old instanceof ColorProvider.Cycle cycle ? cycle :
					new ColorProvider.Cycle(palette, 1);
			case "random_choice" -> old instanceof ColorProvider.RandomChoice random ? random :
					new ColorProvider.RandomChoice(palette);
			case "source_color" -> new ColorProvider.SourceColor();
			default -> ColorProvider.constant(fallback);
		};
	}

	private YHDanmaku.Bullet firstBullet(BulletProvider provider) {
		if (provider instanceof BulletProvider.Constant c) return c.bullet();
		if (provider instanceof BulletProvider.Indexed indexed && !indexed.palette().isEmpty()) return indexed.palette().get(0);
		if (provider instanceof BulletProvider.RandomChoice random && !random.palette().isEmpty()) return random.palette().get(0);
		return YHDanmaku.Bullet.CIRCLE;
	}

	private DanmakuColor firstColor(ColorProvider provider) {
		if (provider instanceof ColorProvider.Constant c) return c.color();
		if (provider instanceof ColorProvider.Indexed indexed && !indexed.palette().isEmpty()) return indexed.palette().get(0);
		if (provider instanceof ColorProvider.ByVariable variable && !variable.palette().isEmpty()) return variable.palette().get(0);
		if (provider instanceof ColorProvider.Cycle cycle && !cycle.palette().isEmpty()) return cycle.palette().get(0);
		if (provider instanceof ColorProvider.RandomChoice random && !random.palette().isEmpty()) return random.palette().get(0);
		return DanmakuColor.WHITE;
	}

	private List<YHDanmaku.Bullet> bulletPalette(BulletProvider provider, YHDanmaku.Bullet fallback) {
		if (provider instanceof BulletProvider.Indexed indexed && !indexed.palette().isEmpty()) return indexed.palette();
		if (provider instanceof BulletProvider.RandomChoice random && !random.palette().isEmpty()) return random.palette();
		return List.of(fallback);
	}

	private List<DanmakuColor> colorPalette(ColorProvider provider, DanmakuColor fallback) {
		if (provider instanceof ColorProvider.Indexed indexed && !indexed.palette().isEmpty()) return indexed.palette();
		if (provider instanceof ColorProvider.ByVariable variable && !variable.palette().isEmpty()) return variable.palette();
		if (provider instanceof ColorProvider.Cycle cycle && !cycle.palette().isEmpty()) return cycle.palette();
		if (provider instanceof ColorProvider.RandomChoice random && !random.palette().isEmpty()) return random.palette();
		return List.of(fallback);
	}

	private String formatBulletList(List<YHDanmaku.Bullet> values) {
		return values.stream().map(YHDanmaku.Bullet::getName)
				.collect(java.util.stream.Collectors.joining(", "));
	}

	private String formatColorList(List<DanmakuColor> values) {
		return values.stream().map(DanmakuColor::format)
				.collect(java.util.stream.Collectors.joining(", "));
	}

	private static List<String> bulletListOptions() {
		List<String> ans = new ArrayList<>();
		for (YHDanmaku.Bullet bullet : YHDanmaku.Bullet.values()) {
			ans.add(bullet.getName());
		}
		return ans;
	}

	private static List<String> colorListOptions() {
		List<String> ans = new ArrayList<>();
		for (DyeColor color : DyeColor.values()) {
			ans.add(color.name().toLowerCase(java.util.Locale.ROOT));
		}
		return ans;
	}

	private static String shooterLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.shooter." + key);
	}

	private void addSpellCircleRow(ResourceLocation current, Consumer<String> onChange) {
		EditBox editBox = addSuggestStringRow("Circle", current.toString(), ActionEditorPanel::spellCircleOptions, onChange);
		catalogTargets.add(editBox);
		completionFolderFunctions.put(editBox, id -> {
			String path = id.replace(':', '/');
			int slash = path.lastIndexOf('/');
			return slash < 0 ? "" : path.substring(0, slash);
		});
		completionLabelFunctions.put(editBox, id -> id.substring(Math.max(id.lastIndexOf('/'), id.indexOf(':')) + 1));
	}

	private static List<String> spellCircleOptions() {
		List<String> ans = new ArrayList<>(YoukaisHomecoming.SPELL.getMerged().map.keySet());
		Collections.sort(ans);
		return ans;
	}

	private static boolean isBulletOption(String option) {
		try {
			YHDanmaku.Bullet.byName(option);
			return true;
		} catch (IllegalArgumentException ignored) {
			return false;
		}
	}

	private List<YHDanmaku.Bullet> parseBulletList(String raw) {
		List<YHDanmaku.Bullet> ans = new ArrayList<>();
		for (String token : splitList(raw)) {
			try {
				ans.add(YHDanmaku.Bullet.byName(token));
			} catch (IllegalArgumentException ignored) {
			}
		}
		return ans;
	}

	private List<DanmakuColor> parseColorList(String raw) {
		List<DanmakuColor> ans = new ArrayList<>();
		for (String token : splitList(raw)) {
			DanmakuColor.parse(token).ifPresent(ans::add);
		}
		return ans;
	}

	private List<String> splitList(String raw) {
		if (raw == null || raw.isBlank()) return List.of();
		List<String> ans = new ArrayList<>();
		for (String token : raw.split("[,\\s]+")) {
			String trimmed = token.trim();
			if (!trimmed.isEmpty()) ans.add(trimmed);
		}
		return ans;
	}

	// --- FireLaser rows ---

	private void buildFireLaserRows(FireLaserAction a) {
		addEnumRow("Laser", YHDanmaku.Laser.values(), a.laserType(), v ->
				notifyLaser(old -> old.withLaserType(v)));

		addEnumRow("Color", DyeColor.values(), a.color(), v ->
				notifyLaser(old -> old.withColor(v)));

		addNumberRow("Lifetime", a.lifetime(), v ->
				notifyLaser(old -> old.withLifetime(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Length", a.length(), v ->
				notifyLaser(old -> old.withLength(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Thickness", a.thickness(), v ->
				notifyLaser(old -> old.withThickness(v), false), EvaluationTiming.SNAPSHOT);

		buildYsmProjectileRows(a);

		addNumberRow("Angle", a.angleOffset(), v ->
				notifyLaser(old -> old.withAngleOffset(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Elevation", a.elevation(), v ->
				notifyLaser(old -> old.withElevation(v), false), EvaluationTiming.SNAPSHOT);

		// AimMode dropdown
		String currentAim = getAimModeType(a.aimMode());
		addStringCycleRow("Aim Mode", AIM_MODE_TYPES, currentAim, newType -> {
			AimMode newMode = createDefaultAimMode(newType);
			notifyLaser(old -> old.withAimMode(newMode));
		});

		addSectionHeader("Group Rotation (post-origin/tilt)");
		if (!isSectionCollapsed("Group Rotation (post-origin/tilt)")) {
			currentDepth++;
			if (a.groupRotation().isPresent()) {
				var gr = a.groupRotation().get();
				addNumberRow("Rot X", gr.rotX(), v ->
						notifyLaser(old -> old.withGroupRotation(Optional.of(new GroupRotation(v,
								old.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
								old.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0))))), false));
				addNumberRow("Rot Y", gr.rotY(), v ->
						notifyLaser(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								old.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
								v,
								old.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0))))), false));
				addNumberRow("Rot Z", gr.rotZ(), v ->
						notifyLaser(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								old.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
								old.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
								v))), false));
				addFullWidthButton("[Remove Group Rotation]", () ->
						notifyLaser(old -> old.withGroupRotation(Optional.empty())));
			} else {
				addFullWidthButton("[+ Group Rotation]", () ->
						notifyLaser(old -> old.withGroupRotation(Optional.of(new GroupRotation(
								NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0))))));
			}
			currentDepth--;
		}

		// OriginConfig mode
		addEnumSubsetRow("Origin", OriginConfig.OriginMode.editorValues(), a.origin().mode(), v -> {
			notifyLaser(old -> {
				var current = old.origin();
				return old.withOrigin(ActionEditorValueUpdates.withOriginMode(current, v));
			});
		});

		// setupTime params
		addIntRow("Prepare", a.setupPrepare(), v ->
				notifyLaser(old -> old.withSetupPrepare(v), false));
		addIntRow("Start", a.setupStart(), v ->
				notifyLaser(old -> old.withSetupStart(v), false));
		addIntRow("End", a.setupEnd(), v ->
				notifyLaser(old -> old.withSetupEnd(v), false));

		// OriginConfig offsets
		buildOriginOffsetRows(a.origin(), newOrigin -> notifyLaser(old -> old.withOrigin(newOrigin), false));

		// Mover
		buildMoverRows(a.mover(),
				newMover -> notifyLaser(old -> old.withMover(newMover)),
				newMover -> notifyLaser(old -> old.withMover(newMover), false));

		// Delayed mover fields
		if (a.delayedV0().isPresent()) {
			addDoubleRow("Delayed V0", a.delayedV0().get(), v ->
					notifyLaser(old -> old.withDelayedV0(Optional.of(v)), false));
		}
		if (a.delayedV1().isPresent()) {
			addDoubleRow("Delayed V1", a.delayedV1().get(), v ->
					notifyLaser(old -> old.withDelayedV1(Optional.of(v)), false));
		}
		if (a.delayedV0().isEmpty() && a.delayedV1().isEmpty()) {
			addFullWidthButton("[+ Delayed Mover]", () -> notifyLaser(old ->
					old.withDelayedV0(Optional.of(0.1)).withDelayedV1(Optional.of(0.5))));
		} else {
			addFullWidthButton("[- Remove Delayed]", () -> notifyLaser(old ->
					old.withDelayedV0(Optional.empty()).withDelayedV1(Optional.empty())));
		}

		// Damage type override: optional, defaults to standard danmaku damage
		if (a.damageType().isPresent()) {
			addEnumRow("Dmg Type", dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.values(),
					a.damageType().get(), v ->
					notifyLaser(old -> old.withDamageType(Optional.of(v))));
			addFullWidthButton("[- Remove Dmg Type]", () ->
					notifyLaser(old -> old.withDamageType(Optional.empty())));
		} else {
			addFullWidthButton("[+ Damage Type]", () ->
					notifyLaser(old -> old.withDamageType(Optional.of(
							dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.ABYSSAL))));
		}

		// === Advanced group (action hooks, mirror FireDanmakuAction) ===
		addSectionHeader("Advanced");
		if (!isSectionCollapsed("Advanced")) {
			currentDepth++;
			// Trail interval (only show if onTrail is used)
			if (a.onTrail().isPresent()) {
				addIntRow("Trail Intv", a.trailInterval(), v ->
						notifyLaser(old -> old.withTrailInterval(v), false));
			}

			// Hit behavior: separate entity/block controls for Laser
			addEnumRow("Hit Entity", HitBehavior.values(), a.hitBehaviorEntity(), v ->
					notifyLaser(old -> old.withHitBehaviorEntity(v)));
			addEnumRow("Hit Block", HitBehavior.values(), a.hitBehaviorBlock(), v ->
					notifyLaser(old -> old.withHitBehaviorBlock(v)));
			currentDepth--;
		}
	}

	// --- FireTextDanmaku rows ---

	private void buildFireTextDanmakuRows(FireTextDanmakuAction a) {
		addStringRow("Text", a.text(), v ->
				notifyTextDanmaku(old -> old.withText(v), false));

		addColorRow("Text Color", a.textColor(), v ->
				notifyTextDanmaku(old -> old.withTextColor(v), false));

		addBooleanRow("Per Char", a.perChar(), v ->
				notifyTextDanmaku(old -> old.withPerChar(v)));

		addNumberRow("Lifetime", a.lifetime(), v ->
				notifyTextDanmaku(old -> old.withLifetime(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Size", a.size(), v ->
				notifyTextDanmaku(old -> old.withSize(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Angle", a.angleOffset(), v ->
				notifyTextDanmaku(old -> old.withAngleOffset(v), false), EvaluationTiming.SNAPSHOT);

		addNumberRow("Elevation", a.elevation(), v ->
				notifyTextDanmaku(old -> old.withElevation(v), false), EvaluationTiming.SNAPSHOT);

		if (!a.perChar()) {
			addNumberRow("Roll", a.roll(), v ->
					notifyTextDanmaku(old -> old.withRoll(v), false), EvaluationTiming.SNAPSHOT);
		}

		// AimMode dropdown
		String currentAim = getAimModeType(a.aimMode());
		addStringCycleRow("Aim Mode", AIM_MODE_TYPES, currentAim, newType -> {
			AimMode newMode = createDefaultAimMode(newType);
			notifyTextDanmaku(old -> old.withAimMode(newMode));
		});

		// OriginConfig mode
		addEnumSubsetRow("Origin", OriginConfig.OriginMode.editorValues(), a.origin().mode(), v -> {
			notifyTextDanmaku(old -> {
				var current = old.origin();
				return old.withOrigin(ActionEditorValueUpdates.withOriginMode(current, v));
			});
		});

		// setupTime params
		addIntRow("Prepare", a.setupPrepare(), v ->
				notifyTextDanmaku(old -> old.withSetupPrepare(v), false));
		addIntRow("Start", a.setupStart(), v ->
				notifyTextDanmaku(old -> old.withSetupStart(v), false));
		addIntRow("End", a.setupEnd(), v ->
				notifyTextDanmaku(old -> old.withSetupEnd(v), false));

		// OriginConfig offsets
		buildOriginOffsetRows(a.origin(), newOrigin -> notifyTextDanmaku(old -> old.withOrigin(newOrigin), false));

		// Mover
		buildMoverRows(a.mover(),
				newMover -> notifyTextDanmaku(old -> old.withMover(newMover)),
				newMover -> notifyTextDanmaku(old -> old.withMover(newMover), false));

		// Damage type override
		if (a.damageType().isPresent()) {
			addEnumRow("Dmg Type", dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.values(),
					a.damageType().get(), v ->
					notifyTextDanmaku(old -> old.withDamageType(Optional.of(v))));
			addFullWidthButton("[- Remove Dmg Type]", () ->
					notifyTextDanmaku(old -> old.withDamageType(Optional.empty())));
		} else {
			addFullWidthButton("[+ Damage Type]", () ->
					notifyTextDanmaku(old -> old.withDamageType(Optional.of(
							dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType.ABYSSAL))));
		}
	}

	private void addBooleanRow(String label, boolean value, Consumer<Boolean> onChange) {
		addBoolRow(label, value, onChange);
	}

	// --- Conditional rows ---

	private void buildConditionalRows(SpellActions.ConditionalAction ca) {
		String currentType = getConditionType(ca.condition());

		addStringCycleRow("Condition", CONDITION_TYPES, currentType, newType -> {
			SpellCondition newCond = createDefaultCondition(newType);
			notifyConditional(old -> new SpellActions.ConditionalAction(newCond, old.ifTrue(), old.ifFalse()));
		});

		buildConditionParamRows("", ca.condition(), (updated, rebuild) ->
				notifyConditional(old -> new SpellActions.ConditionalAction(updated, old.ifTrue(), old.ifFalse()), rebuild));
	}

	private void buildCompoundConditionRows(String prefix, ConditionEditorDraft draft, List<SpellCondition> children) {
		for (int i = 0; i < children.size(); i++) {
			int index = i;
			var child = children.get(i);
			addStringCycleRow(prefix + "Cond " + (i + 1), CONDITION_TYPES, getConditionType(child), type ->
					draft.editChild(index, createDefaultCondition(type), true));
			buildConditionParamRows(prefix + (i + 1) + ":", child, (updated, rebuild) ->
					draft.editChild(index, updated, rebuild));
		}
		addFullWidthButton("[+ Add Condition]", () ->
				draft.editChild(children.size(), new SpellConditions.AlwaysCondition(true), true));
	}

	private void buildConditionParamRows(String prefix, SpellCondition cond, BiConsumer<SpellCondition, Boolean> onChanged) {
		ConditionEditorDraft draft = new ConditionEditorDraft(cond, onChanged);
		if (cond instanceof SpellConditions.AndCondition and) {
			buildCompoundConditionRows(prefix, draft, and.conditions());
		} else if (cond instanceof SpellConditions.OrCondition or) {
			buildCompoundConditionRows(prefix, draft, or.conditions());
		} else if (cond instanceof SpellConditions.TickInterval ti) {
			addIntRow(prefix + "Interval", ti.interval(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.TickInterval) current;
						return new SpellConditions.TickInterval(v, latest.offset());
					}, false));
			addIntRow(prefix + "Offset", ti.offset(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.TickInterval) current;
						return new SpellConditions.TickInterval(latest.interval(), v);
					}, false));
		} else if (cond instanceof SpellConditions.HealthBelow hb) {
			addFloatRow(prefix + "Threshold", hb.threshold(), v ->
					draft.replace(new SpellConditions.HealthBelow(v), false));
		} else if (cond instanceof SpellConditions.HealthAbove ha) {
			addFloatRow(prefix + "Threshold", ha.threshold(), v ->
					draft.replace(new SpellConditions.HealthAbove(v), false));
		} else if (cond instanceof SpellConditions.TickElapsed te) {
			addIntRow(prefix + "Ticks", te.ticks(), v ->
					draft.replace(new SpellConditions.TickElapsed(v), false));
		} else if (cond instanceof SpellConditions.DistanceAbove da) {
			addDoubleRow(prefix + "Distance", da.distance(), v ->
					draft.replace(new SpellConditions.DistanceAbove(v), false));
		} else if (cond instanceof SpellConditions.DistanceBelow db) {
			addDoubleRow(prefix + "Distance", db.distance(), v ->
					draft.replace(new SpellConditions.DistanceBelow(v), false));
		} else if (cond instanceof SpellConditions.HitCountCondition hc) {
			addIntRow(prefix + "Count", hc.count(), v ->
					draft.replace(new SpellConditions.HitCountCondition(v), false));
		} else if (cond instanceof SpellConditions.TargetOnGround) {
			// No parameters - just a label
		} else if (cond instanceof SpellConditions.TargetSpeed ts) {
			addDoubleRow(prefix + "Threshold", ts.threshold(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.TargetSpeed) current;
						return new SpellConditions.TargetSpeed(v, latest.op());
					}, false));
			addStringCycleRow(prefix + "Op", new String[]{">", ">=", "<", "<="}, ts.op(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.TargetSpeed) current;
						return new SpellConditions.TargetSpeed(latest.threshold(), v);
					}, true));
		} else if (cond instanceof SpellConditions.RandomChance rc) {
			addFloatRow(prefix + "Probability", rc.probability(), v ->
					draft.replace(new SpellConditions.RandomChance(v), false));
		} else if (cond instanceof SpellConditions.TargetHealthBelow thb) {
			addFloatRow(prefix + "Threshold", thb.threshold(), v ->
					draft.replace(new SpellConditions.TargetHealthBelow(v), false));
		} else if (cond instanceof SpellConditions.TargetHealthAbove tha) {
			addFloatRow(prefix + "Threshold", tha.threshold(), v ->
					draft.replace(new SpellConditions.TargetHealthAbove(v), false));
		} else if (cond instanceof SpellConditions.TargetIsFlying) {
			// No parameters
		} else if (cond instanceof SpellConditions.TargetIsFallFlying) {
			// No parameters
		} else if (cond instanceof SpellConditions.CasterLowSpeed) {
			// No parameters
		} else if (cond instanceof SpellConditions.HitEntityIsPlayer) {
			// No parameters
		} else if (cond instanceof SpellConditions.AlwaysCondition ac) {
			addStringCycleRow(prefix + "Value", new String[]{"true", "false"},
					ac.value() ? "true" : "false", v ->
					draft.replace(new SpellConditions.AlwaysCondition(v.equals("true")), true));
		} else if (cond instanceof SpellConditions.DynamicTickInterval dti) {
			addNumberRow(prefix + "Period", dti.period(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.DynamicTickInterval) current;
						return new SpellConditions.DynamicTickInterval(v, latest.offset());
					}, false));
			addNumberRow(prefix + "Offset", dti.offset(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.DynamicTickInterval) current;
						return new SpellConditions.DynamicTickInterval(latest.period(), v);
					}, false));
		} else if (cond instanceof SpellConditions.EntityTrait et) {
			addStringRow(prefix + "Trait", et.trait(), v ->
					draft.replace(new SpellConditions.EntityTrait(v), false));
		} else if (cond instanceof SpellConditions.EntityFlagCondition ef) {
			addIntRow(prefix + "Flag", ef.flag(), v ->
					draft.replace(new SpellConditions.EntityFlagCondition(v), false));
		} else if (cond instanceof SpellConditions.CompareNumbers cn) {
			addNumberRow(prefix + "Left", cn.left(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.CompareNumbers) current;
						return new SpellConditions.CompareNumbers(v, latest.op(), latest.right());
					}, false));
			addStringCycleRow(prefix + "Op", new String[]{"<", ">", "==", "!=", "<=", ">="}, cn.op(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.CompareNumbers) current;
						return new SpellConditions.CompareNumbers(latest.left(), v, latest.right());
					}, true));
			addNumberRow(prefix + "Right", cn.right(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.CompareNumbers) current;
						return new SpellConditions.CompareNumbers(latest.left(), latest.op(), v);
					}, false));
		} else if (cond instanceof SpellConditions.VariableCheck vc) {
			addStringRow(prefix + "Key", vc.key(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.VariableCheck) current;
						return new SpellConditions.VariableCheck(v, latest.op(), latest.value());
					}, false));
			addStringCycleRow(prefix + "Op", new String[]{"==", "!=", "<", ">", "<=", ">="}, vc.op(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.VariableCheck) current;
						return new SpellConditions.VariableCheck(latest.key(), v, latest.value());
					}, true));
			addDoubleRow(prefix + "Value", vc.value(), v ->
					draft.update(current -> {
						var latest = (SpellConditions.VariableCheck) current;
						return new SpellConditions.VariableCheck(latest.key(), latest.op(), v);
					}, false));
		} else if (cond instanceof SpellConditions.DifficultyEquals de) {
			addStringCycleRow(prefix + "Difficulty", new String[]{"PEACEFUL", "EASY", "NORMAL", "HARD"},
					difficultyName(de.difficultyId()), v ->
					draft.replace(new SpellConditions.DifficultyEquals(difficultyId(v)), true));
		} else if (cond instanceof SpellConditions.DifficultyAbove da) {
			addStringCycleRow(prefix + "Min Diff", new String[]{"PEACEFUL", "EASY", "NORMAL", "HARD"},
					difficultyName(da.minDifficultyId()), v ->
					draft.replace(new SpellConditions.DifficultyAbove(difficultyId(v)), true));
		} else if (cond instanceof SpellConditions.NotCondition nc) {
			// Show inner condition type and params
			addStringCycleRow(prefix + "Inner", CONDITION_TYPES, getConditionType(nc.condition()), newType ->
					draft.replace(new SpellConditions.NotCondition(createDefaultCondition(newType)), true));
			buildConditionParamRows(prefix + "!", nc.condition(), (inner, rebuild) ->
					draft.replace(new SpellConditions.NotCondition(inner), rebuild));
		}
	}

	// --- SetVariable / AddVariable rows ---

	private void buildSetVariableRows(SpellActions.SetVariable sv) {
		addStringRow("Key", sv.key(), v ->
				notifySimple(old -> new SpellActions.SetVariable(v, ((SpellActions.SetVariable) old).value())));
		addNumberRow("Value", sv.value(), v ->
				notifySimple(old -> new SpellActions.SetVariable(((SpellActions.SetVariable) old).key(), v)));
	}

	private void buildAddVariableRows(SpellActions.AddVariable av) {
		addStringRow("Key", av.key(), v ->
				notifySimple(old -> new SpellActions.AddVariable(v, ((SpellActions.AddVariable) old).delta())));
		addDoubleRow("Delta", av.delta(), v ->
				notifySimple(old -> new SpellActions.AddVariable(((SpellActions.AddVariable) old).key(), v)));
	}

	private void buildEraseEnemyDanmakuRows(EraseEnemyDanmakuAction ee) {
		addNumberRow("Radius", ee.radius(), v ->
				notifySimple(old -> new EraseEnemyDanmakuAction(v, ((EraseEnemyDanmakuAction) old).sessionsOnly())));
		addBoolRow("Sessions Only", ee.sessionsOnly(), v ->
				notifySimple(old -> new EraseEnemyDanmakuAction(((EraseEnemyDanmakuAction) old).radius(), v), true));
	}

	// --- PlaySound rows ---

	private void buildPlaySoundRows(SpellActions.PlaySoundAction ps) {
		addSuggestStringRow("Sound", ps.soundId().toString(), ActionEditorPanel::soundEventOptions, v -> {
			ResourceLocation id = ResourceLocation.tryParse(v);
			if (id != null) notifySimple(old -> new SpellActions.PlaySoundAction(id,
					((SpellActions.PlaySoundAction) old).volume(), ((SpellActions.PlaySoundAction) old).pitch(),
					((SpellActions.PlaySoundAction) old).source(), ((SpellActions.PlaySoundAction) old).origin(),
					((SpellActions.PlaySoundAction) old).radius(), ((SpellActions.PlaySoundAction) old).attenuation()));
		});
		addFloatRow("Volume", ps.volume(), v ->
				notifySimple(old -> new SpellActions.PlaySoundAction(
						((SpellActions.PlaySoundAction) old).soundId(), v, ((SpellActions.PlaySoundAction) old).pitch(),
						((SpellActions.PlaySoundAction) old).source(), ((SpellActions.PlaySoundAction) old).origin(),
						((SpellActions.PlaySoundAction) old).radius(), ((SpellActions.PlaySoundAction) old).attenuation())));
		addFloatRow("Pitch", ps.pitch(), v ->
				notifySimple(old -> new SpellActions.PlaySoundAction(
						((SpellActions.PlaySoundAction) old).soundId(), ((SpellActions.PlaySoundAction) old).volume(), v,
						((SpellActions.PlaySoundAction) old).source(), ((SpellActions.PlaySoundAction) old).origin(),
						((SpellActions.PlaySoundAction) old).radius(), ((SpellActions.PlaySoundAction) old).attenuation())));
		addEnumRow("Source", net.minecraft.sounds.SoundSource.values(), ps.source(), v ->
				notifySimple(old -> new SpellActions.PlaySoundAction(((SpellActions.PlaySoundAction) old).soundId(),
						((SpellActions.PlaySoundAction) old).volume(), ((SpellActions.PlaySoundAction) old).pitch(), v,
						((SpellActions.PlaySoundAction) old).origin(), ((SpellActions.PlaySoundAction) old).radius(),
						((SpellActions.PlaySoundAction) old).attenuation())));
		addEnumRow("Origin", dev.xkmc.youkaishomecoming.content.spell.feedback.CueOrigin.values(), ps.origin(), v ->
				notifySimple(old -> new SpellActions.PlaySoundAction(((SpellActions.PlaySoundAction) old).soundId(),
						((SpellActions.PlaySoundAction) old).volume(), ((SpellActions.PlaySoundAction) old).pitch(),
						((SpellActions.PlaySoundAction) old).source(), v, ((SpellActions.PlaySoundAction) old).radius(),
						((SpellActions.PlaySoundAction) old).attenuation())));
		addDoubleRow("Radius", ps.radius(), v -> notifySimple(old -> new SpellActions.PlaySoundAction(
				((SpellActions.PlaySoundAction) old).soundId(), ((SpellActions.PlaySoundAction) old).volume(),
				((SpellActions.PlaySoundAction) old).pitch(), ((SpellActions.PlaySoundAction) old).source(),
				((SpellActions.PlaySoundAction) old).origin(), v, ((SpellActions.PlaySoundAction) old).attenuation())));
		addBoolRow("Attenuation", ps.attenuation(), v -> notifySimple(old -> new SpellActions.PlaySoundAction(
				((SpellActions.PlaySoundAction) old).soundId(), ((SpellActions.PlaySoundAction) old).volume(),
				((SpellActions.PlaySoundAction) old).pitch(), ((SpellActions.PlaySoundAction) old).source(),
				((SpellActions.PlaySoundAction) old).origin(), ((SpellActions.PlaySoundAction) old).radius(), v)));
		addButtonRow("Save preset", () -> SoundPresetStore.save(soundEditBox == null ? ps.soundId().toString() : soundEditBox.getValue()));
		addListSuggestStringRow("Load preset", "", SoundPresetStore::list, value -> {
			if (soundEditBox != null && !value.isBlank()) soundEditBox.setValue(value);
		});
		addButtonRow("Delete preset", () -> SoundPresetStore.remove(soundEditBox == null ? ps.soundId().toString() : soundEditBox.getValue()));
	}

	private static List<String> soundEventOptions() {
		return ForgeRegistries.SOUND_EVENTS.getKeys().stream()
				.map(ResourceLocation::toString)
				.sorted()
				.toList();
	}

	private void buildCameraShakeRows(dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction action) {
		addEnumRow("Origin", dev.xkmc.youkaishomecoming.content.spell.feedback.CueOrigin.values(), action.origin(), v ->
				notifySimple(old -> new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(v,
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).intensity(),
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).duration(),
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).frequency(),
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).radius(),
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).falloff(),
						((dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old).channel()), true));
		addNumberRow("Intensity", action.intensity(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), v, o.duration(), o.frequency(), o.radius(), o.falloff(), o.channel());
		}));
		addNumberRow("Duration", action.duration(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), o.intensity(), v, o.frequency(), o.radius(), o.falloff(), o.channel());
		}));
		addNumberRow("Frequency", action.frequency(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), o.intensity(), o.duration(), v, o.radius(), o.falloff(), o.channel());
		}));
		addNumberRow("Radius", action.radius(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), o.intensity(), o.duration(), o.frequency(), v, o.falloff(), o.channel());
		}));
		addEnumRow("Falloff", dev.xkmc.youkaishomecoming.content.spell.feedback.CueFalloff.values(), action.falloff(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), o.intensity(), o.duration(), o.frequency(), o.radius(), v, o.channel());
		}, true));
		addStringRow("Channel", action.channel(), v -> notifySimple(old -> {
			var o = (dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) old;
			return new dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction(o.origin(), o.intensity(), o.duration(), o.frequency(), o.radius(), o.falloff(), v);
		}));
	}

	private void buildRunCommandRows(RunCommandAction rc) {
		addEnumRow("Mode", RunCommandAction.Mode.values(), rc.mode(), v ->
				notifySimple(old -> new RunCommandAction(v, ((RunCommandAction) old).hitContext(),
						((RunCommandAction) old).command()), true));
		addEnumSubsetRow("Hit Context", availableRunCommandHitContexts(), rc.hitContext(), v ->
				notifySimple(old -> new RunCommandAction(((RunCommandAction) old).mode(), v,
						((RunCommandAction) old).command()), true));
		addSuggestStringRow("Command", rc.command(), List::of, v ->
				notifySimple(old -> new RunCommandAction(((RunCommandAction) old).mode(),
					((RunCommandAction) old).hitContext(), v)));
		addButtonRow("Save preset", () -> CommandPresetStore.save(commandEditBox == null ? rc.command() : commandEditBox.getValue()));
		addListSuggestStringRow("Load preset", "", CommandPresetStore::list, value -> {
			if (commandEditBox != null && !value.isBlank()) commandEditBox.setValue(value);
		});
		addButtonRow("Delete preset", () -> CommandPresetStore.remove(commandEditBox == null ? rc.command() : commandEditBox.getValue()));
	}

	/** Uses the same Brigadier-backed component as the vanilla command block screen. */
	private boolean requestVanillaCommandSuggestions(@Nullable EditBox editBox) {
		if (!ensureVanillaCommandSuggestions(editBox)) return false;
		commandSuggestions.setAllowSuggestions(true);
		closeStringCompletion();
		commandSuggestions.updateCommandInfo();
		commandSuggestions.showSuggestions(true);
		return true;
	}

	private boolean ensureVanillaCommandSuggestions(@Nullable EditBox editBox) {
		if (editBox == null || editBox != commandEditBox) return false;
		var mc = Minecraft.getInstance();
		var connection = mc.getConnection();
		if (connection == null || connection.getCommands() == null || mc.screen == null) return false;
		if (commandSuggestions == null) {
			commandSuggestions = new CommandSuggestions(mc, mc.screen, editBox, mc.font,
					true, true, 0, 10, false, Integer.MIN_VALUE);
			commandSuggestions.setAllowSuggestions(false);
			commandSuggestions.updateCommandInfo();
		}
		return true;
	}

	private int commandSuggestionOffsetY() {
		if (commandEditBox == null) return 0;
		int desired = commandEditBox.getY() + commandEditBox.getHeight();
		if (desired + 120 > y + h) desired = commandEditBox.getY() - 120;
		return desired - 72;
	}

	private RunCommandAction.HitContext[] availableRunCommandHitContexts() {
		String nearestHitBranch = null;
		if (currentActionPath != null) {
			for (ActionListPanel.PathEntry entry : currentActionPath.path()) {
				if ("onHitEntity".equals(entry.branch()) || "onHitBlock".equals(entry.branch())) {
					nearestHitBranch = entry.branch();
				}
			}
		}
		if ("onHitEntity".equals(nearestHitBranch)) {
			return new RunCommandAction.HitContext[]{
					RunCommandAction.HitContext.DEFAULT,
					RunCommandAction.HitContext.AS_HIT_ENTITY,
					RunCommandAction.HitContext.AT_ENTITY_POS
			};
		}
		if ("onHitBlock".equals(nearestHitBranch)) {
			return new RunCommandAction.HitContext[]{
					RunCommandAction.HitContext.DEFAULT,
					RunCommandAction.HitContext.AT_BLOCK_POS
			};
		}
		return new RunCommandAction.HitContext[]{RunCommandAction.HitContext.DEFAULT};
	}

	private void buildShowSpellTitleRows(ShowSpellTitleAction sta) {
		addStringRow("Display Name", spellDisplayNameSupplier.get(), spellDisplayNameUpdater);
		addStringRow("Description", sta.description(), v ->
				notifySimple(old -> new ShowSpellTitleAction("", v,
						((ShowSpellTitleAction) old).duration(), ((ShowSpellTitleAction) old).radius(),
						((ShowSpellTitleAction) old).presentation())));
		addIntRow("Duration", sta.duration(), v ->
				notifySimple(old -> new ShowSpellTitleAction("",
						((ShowSpellTitleAction) old).description(), v, ((ShowSpellTitleAction) old).radius(),
						((ShowSpellTitleAction) old).presentation())));
		addDoubleRow("Radius", sta.radius(), v ->
				notifySimple(old -> new ShowSpellTitleAction("",
						((ShowSpellTitleAction) old).description(), ((ShowSpellTitleAction) old).duration(), v,
						((ShowSpellTitleAction) old).presentation())));
		SpellTitleStyle style = sta.presentation();
		addSectionHeader(spellTitleLabel("presentation"));
		addSuggestStringRow(spellTitleLabel("image_namespace"), spellTitleImageNamespace,
				() -> spellTitleImageOptions().stream().map(id -> id.substring(0, id.indexOf(':'))).distinct().toList(),
				value -> spellTitleImageNamespace = value.trim())
				.setTooltip(Tooltip.create(Component.translatable("youkaishomecoming.spell_editor.title.image_namespace_help")));
		spellTitleImageEditBox = addSuggestStringRow(spellTitleLabel("background"),
				style.background().map(ResourceLocation::toString).orElse(""),
				() -> spellTitleImageOptions().stream().filter(id -> spellTitleImageNamespace.isBlank()
						|| id.startsWith(spellTitleImageNamespace + ":")).toList(), v -> {
			ResourceLocation texture = ResourceLocation.tryParse(v.trim());
			if (v.isBlank() || texture != null) {
				updateSpellTitleStyle(s -> s.withBackground(v.isBlank() ? Optional.empty() : Optional.of(texture)), false);
			}
		});
		folderCompletionTargets.add(spellTitleImageEditBox);
		completionFolderFunctions.put(spellTitleImageEditBox, value -> {
			int slash = value.lastIndexOf('/');
			return slash < 0 ? value.substring(0, value.indexOf(':')) : value.substring(0, slash);
		});
		completionLabelFunctions.put(spellTitleImageEditBox, value -> value.substring(value.lastIndexOf('/') + 1));
		spellTitleImageEditBox.setTooltip(Tooltip.create(Component.translatable("youkaishomecoming.spell_editor.title.image_picker_help")));
		addFloatRow(spellTitleLabel("background_scale"), style.backgroundScale().orElseGet(
				() -> YHModConfig.CLIENT.spellTitleBackgroundScale.get().floatValue()), v -> {
			if (Float.isFinite(v) && v >= 0.05f && v <= 8) updateSpellTitleStyle(s -> s.withBackgroundScale(v), false);
		});
		addFloatRow(spellTitleLabel("background_x"), style.backgroundX().orElseGet(
				() -> YHModConfig.CLIENT.spellTitleBackgroundX.get().floatValue()), v -> {
			if (Float.isFinite(v) && Math.abs(v) <= 4096) updateSpellTitleStyle(s -> s.withBackgroundX(v), false);
		});
		addFloatRow(spellTitleLabel("background_y"), style.backgroundY().orElseGet(
				() -> YHModConfig.CLIENT.spellTitleBackgroundY.get().floatValue()), v -> {
			if (Float.isFinite(v) && Math.abs(v) <= 4096) updateSpellTitleStyle(s -> s.withBackgroundY(v), false);
		});
		var directions = SpellTitleStyle.GradientDirection.values();
		addStringOptionRow(spellTitleLabel("gradient_direction"),
				java.util.Arrays.stream(directions).map(SpellTitleStyle.GradientDirection::getSerializedName).toArray(String[]::new),
				java.util.Arrays.stream(directions).map(value -> spellTitleLabel(value.getSerializedName())).toArray(String[]::new),
				style.gradientDirection().orElseGet(() -> YHModConfig.CLIENT.spellTitleGradientDirection.get()).getSerializedName(),
				value -> updateSpellTitleStyle(s -> s.withGradientDirection(
						SpellTitleStyle.GradientDirection.valueOf(value.toUpperCase(java.util.Locale.ROOT))), false));
		addColorRow(spellTitleLabel("gradient_start"), style.gradientStart().orElseGet(
				() -> YHModConfig.CLIENT.spellTitleGradientStart.get()), v -> updateSpellTitleStyle(s -> s.withGradientStart(v), false));
		addColorRow(spellTitleLabel("gradient_end"), style.gradientEnd().orElseGet(
				() -> YHModConfig.CLIENT.spellTitleGradientEnd.get()), v -> updateSpellTitleStyle(s -> s.withGradientEnd(v), false));
		addButtonRow(spellTitleLabel("reset"), () -> updateSpellTitleStyle(s -> SpellTitleStyle.DEFAULT, true));
	}

	private List<String> spellTitleImageOptions() {
		int version = SpellTitleRenderer.resourceVersion();
		if (spellTitleImageCatalogVersion != version) {
			// Only enumerate resource IDs here. Decode the single hovered image on demand.
			spellTitleImageCatalog = Minecraft.getInstance().getResourceManager()
					.listResources("textures", id -> id.getPath().endsWith(".png")).keySet().stream()
					.map(ResourceLocation::toString).sorted().toList();
			spellTitleImageCatalogVersion = version;
		}
		return spellTitleImageCatalog;
	}

	private static String spellTitleLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.title." + key);
	}

	private static String spellInvulnerabilityLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.invulnerable." + key);
	}

	private void updateSpellTitleStyle(Function<SpellTitleStyle, SpellTitleStyle> update, boolean refresh) {
		notifySimple(old -> {
			var title = (ShowSpellTitleAction) old;
			return new ShowSpellTitleAction("", title.description(), title.duration(), title.radius(), update.apply(title.presentation()));
		}, refresh);
	}

	private void buildSetSpellCircleRows(SetSpellCircleAction sca) {
		addEnumRow("Mode", SetSpellCircleAction.Mode.values(), sca.mode(), v ->
				notifySimple(old -> new SetSpellCircleAction(v, ((SetSpellCircleAction) old).circle(),
						((SetSpellCircleAction) old).size()), true));
		if (sca.mode() == SetSpellCircleAction.Mode.SET) {
			addSpellCircleRow(sca.circle(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) {
					notifySimple(old -> new SetSpellCircleAction(((SetSpellCircleAction) old).mode(), id,
							((SetSpellCircleAction) old).size()), true);
				}
			});
			addFloatRow("Size", sca.size(), v ->
					notifySimple(old -> new SetSpellCircleAction(((SetSpellCircleAction) old).mode(),
							((SetSpellCircleAction) old).circle(), v)));
		}
	}

	private void buildSetSpellHealthRows(SetSpellHealthAction action) {
		addEnumRow("Mode", SetSpellHealthAction.Mode.values(), action.mode(), v ->
				notifySimple(old -> new SetSpellHealthAction(v,
						((SetSpellHealthAction) old).health(), ((SetSpellHealthAction) old).duration(),
						((SetSpellHealthAction) old).onTimeout(), ((SetSpellHealthAction) old).onBreak()), true));
		if (action.mode() == SetSpellHealthAction.Mode.SET) {
			addStringRow("Display Name", spellDisplayNameSupplier.get(), spellDisplayNameUpdater);
			addNumberRow("Health", action.health(), v -> notifySimple(old ->
					new SetSpellHealthAction(((SetSpellHealthAction) old).mode(), v,
							((SetSpellHealthAction) old).duration(), ((SetSpellHealthAction) old).onTimeout(),
							((SetSpellHealthAction) old).onBreak())));
			addNumberRow(spellInitializationLabel("battle_duration"), action.duration(), v -> notifySimple(old ->
					new SetSpellHealthAction(((SetSpellHealthAction) old).mode(),
							((SetSpellHealthAction) old).health(), v, ((SetSpellHealthAction) old).onTimeout(),
							((SetSpellHealthAction) old).onBreak())));
			buildSpellHealthTargetRows("Timeout", true, action.onTimeout());
			buildSpellHealthTargetRows("Break", false, action.onBreak());
			if (currentActionPath != null && SpellInitializationLinks.isInitializer(currentAction)) {
				addSectionHeader(spellInitializationLabel("declaration"));
				buildSpellInitializationLinkRows(SpellInitializationLinks.Kind.TITLE);
				buildSpellInitializationLinkRows(SpellInitializationLinks.Kind.CARD);
				buildSpellInitializationLinkRows(SpellInitializationLinks.Kind.INVULNERABILITY);
			}
		}
	}

	private static String spellInitializationLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.init." + key);
	}

	private static String spellFreezeLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.freeze_on_tick." + key);
	}

	private void buildInvulnerabilityFreezeRows(SetInvulnerableAction owner) {
		SpellAction linked = invulnerabilityFreezeSupplier.get();
		boolean enabled = InvulnerabilityFreezeLinks.isEnabled(linked);
		addBoolRow(spellInvulnerabilityLabel("freeze_on_tick"), enabled, value -> {
			SpellAction next = InvulnerabilityFreezeLinks.withEnabled(invulnerabilityFreezeSupplier.get(), value,
					() -> {
						SpellAction selected = SpellInitializationLinks.unwrap(currentAction);
						NumberProvider duration = selected instanceof SetInvulnerableAction latest
								? latest.duration() : owner.duration();
						return new FreezeOnTickAction(duration);
					});
			invulnerabilityFreezeUpdater.accept(next);
		});
		rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
				"youkaishomecoming.spell_editor.invulnerable.freeze_on_tick_help")));
		if (!enabled || !(InvulnerabilityFreezeLinks.unwrap(linked) instanceof FreezeOnTickAction freeze)) return;
		addNumberRow(spellFreezeLabel("duration"), freeze.duration(), value -> {
			if (InvulnerabilityFreezeLinks.unwrap(invulnerabilityFreezeSupplier.get()) instanceof FreezeOnTickAction) {
				invulnerabilityFreezeUpdater.accept(new FreezeOnTickAction(value));
			}
		});
	}

	private void buildSpellInitializationLinkRows(SpellInitializationLinks.Kind kind) {
		SpellAction linked = initializationLinkSupplier.apply(kind);
		boolean enabled = SpellInitializationLinks.isEnabled(linked);
		addBoolRow(spellInitializationLabel(kind.labelKey), enabled, value -> {
			SpellAction next = SpellInitializationLinks.withEnabled(initializationLinkSupplier.apply(kind), value,
					() -> createDefaultAction(kind.actionType));
			initializationLinkUpdater.accept(kind, next);
		});
		rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
				"youkaishomecoming.spell_editor.init.declaration_help")));
		if (!enabled) return;
		if (linked instanceof SetInvulnerableAction protection) {
			addNumberRow(spellInvulnerabilityLabel("duration"), protection.duration(), value -> {
				if (initializationLinkSupplier.apply(kind) instanceof SetInvulnerableAction current) {
					initializationLinkUpdater.accept(kind, new SetInvulnerableAction(value));
				}
			});
			rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
					"youkaishomecoming.spell_editor.invulnerable.help")));
			addButtonRow(spellInitializationLabel("edit_invulnerable"), () -> initializationLinkSelector.accept(kind));
		} else {
			addButtonRow(spellInitializationLabel("edit_" + kind.labelKey), () -> initializationLinkSelector.accept(kind));
		}
	}

	private void buildSpellHealthTargetRows(String prefix, boolean timeout, Optional<SpellAction> target) {
		SpellHealthTargetType type = target.map(value -> value instanceof SpellActions.ForceSpell
				? SpellHealthTargetType.SPELL : SpellHealthTargetType.PHASE).orElse(SpellHealthTargetType.NONE);
		addEnumRow(prefix + " Target", SpellHealthTargetType.values(), type,
				value -> updateSpellHealthTarget(timeout, defaultSpellHealthTarget(value), true));
		if (target.orElse(null) instanceof SpellActions.ForcePhase forcePhase) {
			List<ResourceLocation> options = phaseOptionsSupplier.get();
			if (options != null && !options.isEmpty()) {
				addChoiceRow(prefix + " Phase", options, forcePhase.phaseId(), this::formatPhaseOption,
						id -> updateSpellHealthForcePhaseTarget(timeout,
								current -> ActionEditorValueUpdates.withPhaseId(current, id), false));
			} else {
				addStringRow(prefix + " Phase", forcePhase.phaseId().toString(), value -> {
					ResourceLocation id = ResourceLocation.tryParse(value);
					if (id != null) updateSpellHealthForcePhaseTarget(timeout,
							current -> ActionEditorValueUpdates.withPhaseId(current, id), false);
				});
			}
			addBoolRow(prefix + " Clear Screen", forcePhase.clearScreen(), value ->
					updateSpellHealthForcePhaseTarget(timeout,
							current -> ActionEditorValueUpdates.withPhaseClearScreen(current, value), true));
		} else if (target.orElse(null) instanceof SpellActions.ForceSpell forceSpell) {
			List<ResourceLocation> options = spellOptionsSupplier.get();
			if (options != null && !options.isEmpty()) {
				addChoiceRow(prefix + " Spell", options, forceSpell.spellId(), this::formatSpellOption,
						id -> updateSpellHealthForceSpellTarget(timeout,
								current -> ActionEditorValueUpdates.withSpellId(current, id), false));
			} else {
				addStringRow(prefix + " Spell", forceSpell.spellId().toString(), value -> {
					ResourceLocation id = ResourceLocation.tryParse(value);
					if (id != null) updateSpellHealthForceSpellTarget(timeout,
							current -> ActionEditorValueUpdates.withSpellId(current, id), false);
				});
			}
			addBoolRow(prefix + " Clear Screen", forceSpell.clearScreen(), value ->
					updateSpellHealthForceSpellTarget(timeout,
							current -> ActionEditorValueUpdates.withSpellClearScreen(current, value), true));
		}
	}

	private void updateSpellHealthForcePhaseTarget(boolean timeout,
			Function<SpellActions.ForcePhase, SpellActions.ForcePhase> modifier, boolean rebuild) {
		modifySpellHealthTarget(timeout, target ->
				target.orElse(null) instanceof SpellActions.ForcePhase current
						? Optional.of(modifier.apply(current)) : target, rebuild);
	}

	private void updateSpellHealthForceSpellTarget(boolean timeout,
			Function<SpellActions.ForceSpell, SpellActions.ForceSpell> modifier, boolean rebuild) {
		modifySpellHealthTarget(timeout, target ->
				target.orElse(null) instanceof SpellActions.ForceSpell current
						? Optional.of(modifier.apply(current)) : target, rebuild);
	}

	private Optional<SpellAction> defaultSpellHealthTarget(SpellHealthTargetType type) {
		if (type == SpellHealthTargetType.NONE) return Optional.empty();
		if (type == SpellHealthTargetType.PHASE) {
			List<ResourceLocation> options = phaseOptionsSupplier.get();
			ResourceLocation id = options != null && !options.isEmpty() ? options.get(0)
					: new ResourceLocation("youkaishomecoming", "main");
			return Optional.of(new SpellActions.ForcePhase(id, true));
		}
		List<ResourceLocation> options = spellOptionsSupplier.get();
		ResourceLocation id = options != null && !options.isEmpty() ? options.get(0)
				: new ResourceLocation("youkaishomecoming", "main");
		return Optional.of(new SpellActions.ForceSpell(id, true));
	}

	private void updateSpellHealthTarget(boolean timeout, Optional<SpellAction> target, boolean rebuild) {
		modifySpellHealthTarget(timeout, current -> target, rebuild);
	}

	private void modifySpellHealthTarget(boolean timeout,
			Function<Optional<SpellAction>, Optional<SpellAction>> modifier, boolean rebuild) {
		notifySimple(old -> {
			SetSpellHealthAction action = (SetSpellHealthAction) old;
			Optional<SpellAction> current = timeout ? action.onTimeout() : action.onBreak();
			Optional<SpellAction> target = modifier.apply(current);
			return new SetSpellHealthAction(action.mode(), action.health(), action.duration(),
					timeout ? target : action.onTimeout(), timeout ? action.onBreak() : target);
		}, rebuild);
	}

	// --- ForcePhase rows ---

	private void buildForcePhaseRows(SpellActions.ForcePhase fp) {
		List<ResourceLocation> phaseOptions = phaseOptionsSupplier.get();
		if (phaseOptions != null && !phaseOptions.isEmpty()) {
			addChoiceRow("Phase ID", phaseOptions, fp.phaseId(), this::formatPhaseOption, id ->
					notifySimple(old -> ActionEditorValueUpdates.withPhaseId(
							(SpellActions.ForcePhase) old, id)));
		} else {
			addStringRow("Phase ID", fp.phaseId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> ActionEditorValueUpdates.withPhaseId(
						(SpellActions.ForcePhase) old, id));
			});
		}
		if (phaseOptions == null || !phaseOptions.contains(fp.phaseId())) {
			addStringRow("Raw ID", fp.phaseId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> ActionEditorValueUpdates.withPhaseId(
						(SpellActions.ForcePhase) old, id));
			});
		}
		addBoolRow("Clear Screen", fp.clearScreen(), v ->
				notifySimple(old -> ActionEditorValueUpdates.withPhaseClearScreen(
						(SpellActions.ForcePhase) old, v), true));
	}

	private String formatPhaseOption(ResourceLocation phaseId) {
		String formatted = phaseDisplayFormatter.apply(phaseId);
		if (formatted == null || formatted.isBlank()) {
			return phaseId.toString();
		}
		return formatted;
	}

	private <T> void addChoiceRow(String label, List<T> values, T current,
			Function<T, String> display, Consumer<T> onChange) {
		if (values == null || values.isEmpty()) return;
		List<EditorCatalogTree.Entry> entries = values.stream().map(value ->
				new EditorCatalogTree.Entry(value.toString(), display.apply(value), resourceFolder(value.toString()))).toList();
		String currentLabel = display.apply(current) + (values.contains(current) ? "" : " (missing)");
		var button = Button.builder(Component.literal(currentLabel + " \u25BC"), anchor ->
				openSelection(entries, current.toString(), true, anchor, id ->
						values.stream().filter(value -> value.toString().equals(id)).findFirst().ifPresent(onChange)))
				.bounds(0, 0, w - LABEL_WIDTH - PADDING * 3, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, button, false));
	}

	private void buildForceSpellRows(SpellActions.ForceSpell fs) {
		List<ResourceLocation> spellOptions = spellOptionsSupplier.get();
		if (spellOptions != null && !spellOptions.isEmpty()) {
			addChoiceRow("Spell ID", spellOptions, fs.spellId(), this::formatSpellOption, id ->
					notifySimple(old -> ActionEditorValueUpdates.withSpellId(
							(SpellActions.ForceSpell) old, id)));
		} else {
			addStringRow("Spell ID", fs.spellId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> ActionEditorValueUpdates.withSpellId(
						(SpellActions.ForceSpell) old, id));
			});
		}
		if (spellOptions == null || !spellOptions.contains(fs.spellId())) {
			addStringRow("Raw ID", fs.spellId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> ActionEditorValueUpdates.withSpellId(
						(SpellActions.ForceSpell) old, id));
			});
		}
		addBoolRow("Clear Screen", fs.clearScreen(), v ->
				notifySimple(old -> ActionEditorValueUpdates.withSpellClearScreen(
						(SpellActions.ForceSpell) old, v), true));
	}

	private void buildFireSpellRows(SpellActions.FireSpell fs) {
		List<ResourceLocation> spellOptions = spellOptionsSupplier.get();
		if (spellOptions != null && !spellOptions.isEmpty()) {
			addChoiceRow("Spell ID", spellOptions, fs.spellId(), this::formatSpellOption, id ->
					notifySimple(old -> new SpellActions.FireSpell(id,
							((SpellActions.FireSpell) old).phaseId(), ((SpellActions.FireSpell) old).duration())));
		} else {
			addStringRow("Spell ID", fs.spellId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> new SpellActions.FireSpell(id,
						((SpellActions.FireSpell) old).phaseId(), ((SpellActions.FireSpell) old).duration()));
			});
		}
		if (spellOptions == null || !spellOptions.contains(fs.spellId())) {
			addStringRow("Raw ID", fs.spellId().toString(), v -> {
				ResourceLocation id = ResourceLocation.tryParse(v);
				if (id != null) notifySimple(old -> new SpellActions.FireSpell(id,
						((SpellActions.FireSpell) old).phaseId(), ((SpellActions.FireSpell) old).duration()));
			});
		}
		addStringRow("Phase ID", fs.phaseId().map(ResourceLocation::toString).orElse(""), v -> {
			ResourceLocation id = v == null || v.isBlank() ? null : ResourceLocation.tryParse(v);
			if (id != null || v == null || v.isBlank()) {
				notifySimple(old -> new SpellActions.FireSpell(((SpellActions.FireSpell) old).spellId(),
						Optional.ofNullable(id), ((SpellActions.FireSpell) old).duration()));
			}
		});
		addNumberRow("Duration", fs.duration(), v ->
				notifySimple(old -> new SpellActions.FireSpell(((SpellActions.FireSpell) old).spellId(),
						((SpellActions.FireSpell) old).phaseId(), v)));
	}

	private String formatSpellOption(ResourceLocation spellId) {
		String formatted = spellDisplayFormatter.apply(spellId);
		if (formatted == null || formatted.isBlank()) {
			return spellId.toString();
		}
		return formatted;
	}

	// --- RepeatAction rows ---

	private static String trackLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor.action.track." + key);
	}

	private void buildRepeatRows(SpellActions.RepeatAction ra) {
		addNumberRow("Count", ra.count(), v ->
				notifySimple(old -> {
					var r = (SpellActions.RepeatAction) old;
					return new SpellActions.RepeatAction(v, r.indexVariable(), r.body());
				}));
		addStringRow("Index Var", ra.indexVariable(), v ->
				notifySimple(old -> {
					var r = (SpellActions.RepeatAction) old;
					return new SpellActions.RepeatAction(r.count(), v, r.body());
				}));
	}

	// --- Delay rows ---

	private void buildDelayRows(DelayAction da) {
		addNumberRow("Delay Ticks", da.delayTicks(), v ->
				notifySimple(old -> {
					var d = (DelayAction) old;
					return new DelayAction(v, d.body());
				}));
	}

	// --- Teleport rows ---

	private void buildTeleportRows(TeleportAction ta) {
		addEnumSubsetRow("Origin", OriginConfig.OriginMode.editorValues(), ta.destination().mode(), v -> {
			notifySimple(old -> {
				var teleport = (TeleportAction) old;
				var current = teleport.destination();
				var newDest = ActionEditorValueUpdates.withOriginMode(current, v);
				return new TeleportAction(newDest, teleport.playSound());
			});
		});
		buildOriginOffsetRows(ta.destination(), newDest ->
				notifySimple(old -> new TeleportAction(newDest, ((TeleportAction) old).playSound())));
		addBoolRow("Play Sound", ta.playSound(), v ->
				notifySimple(old -> new TeleportAction(((TeleportAction) old).destination(), v)));
	}

	// --- Burst rows ---

	private void buildBurstRows(BurstAction ba) {
		addIntRow("Waves", ba.waves(), v ->
				notifySimple(old -> {
					var b = (BurstAction) old;
					return new BurstAction(Math.max(1, v), b.interval(), b.waveVariable(), b.body());
				}));
		addIntRow("Interval", ba.interval(), v ->
				notifySimple(old -> {
					var b = (BurstAction) old;
					return new BurstAction(b.waves(), Math.max(0, v), b.waveVariable(), b.body());
				}));
		addStringRow("Wave Var", ba.waveVariable(), v ->
				notifySimple(old -> {
					var b = (BurstAction) old;
					return new BurstAction(b.waves(), b.interval(), v, b.body());
				}));
	}

	// --- Sequence rows ---

	private void buildSequenceRows(SpellActions.SequenceAction sa) {
		addIntRow("Actions", sa.actions().size(), v -> {}); // read-only count display
	}

	// --- Confine Target rows ---

	private void buildConfineTargetRows(ConfineTargetAction cta) {
		addDoubleRow("Max Distance", cta.maxDistance(), v ->
				notifySimple(old -> new ConfineTargetAction(v, ((ConfineTargetAction) old).pushSpeed())));
		addDoubleRow("Push Speed", cta.pushSpeed(), v ->
				notifySimple(old -> new ConfineTargetAction(((ConfineTargetAction) old).maxDistance(), v)));
	}

	// --- Entity NBT merge rows ---

	private void buildSetEntityNbtRows(SetEntityNbtAction action) {
		addStringOptionRow(SpellEditorLocalization.text("youkaishomecoming.spell_editor.entity_nbt.target"),
				new String[]{"CASTER", "HIT_ENTITY", "TARGET"},
				java.util.Arrays.stream(SetEntityNbtAction.Target.values()).map(value -> SpellEditorLocalization.text(
						"youkaishomecoming.spell_editor.entity_nbt.target." + value.name().toLowerCase(java.util.Locale.ROOT)))
						.toArray(String[]::new), action.target().name(), value ->
						notifySimple(old -> new SetEntityNbtAction(SetEntityNbtAction.Target.valueOf(value), ((SetEntityNbtAction) old).nbt())));
		addStringRow("NBT", action.nbt(), value ->
				notifySimple(old -> new SetEntityNbtAction(((SetEntityNbtAction) old).target(), value)));
		var box = (EditBox) rows.get(rows.size() - 1).widget();
		box.setMaxLength(32767);
		box.setValue(action.nbt());
		box.setTooltip(Tooltip.create(Component.translatable("youkaishomecoming.spell_editor.entity_nbt.help")));
	}

	// --- YSM Hint rows ---

	private void buildYsmRenderRows(YsmRenderAction yra) {
		String model = ysmClipCatalogModel;
		if (model.isBlank()) {
			model = YsmModelCatalogBridge.modelForClip(yra.clip(), ysmPreviewModel.get());
			ysmClipCatalogModel = model;
		}
		addYsmCatalogRow(ysmLabel("action.model"), model, YsmModelCatalogBridge::modelIds,
				value -> ysmClipCatalogModel = value);
		rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.literal(
				SpellEditorLocalization.text("youkaishomecoming.spell_editor.catalog.clip_model_help"))));
		addYsmClipRow(() -> ysmClipCatalogModel, yra.clip(),
				v -> notifySimple(old -> ((YsmRenderAction) old).withClip(v), false));
		addIntRow(ysmLabel("action.duration"), yra.duration(), v ->
				notifySimple(old -> ((YsmRenderAction) old).withDuration(v)));
		rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.translatable(
				"youkaishomecoming.spell_editor.ysm_clip.help")));
	}

	private void addYsmModelRow(String current, Consumer<String> onChange) {
		addYsmCatalogRow(ysmLabel("action.model"), current, YsmModelCatalogBridge::modelIds, onChange);
	}

	/** Model selector shared by projectile presentation rows. */
	private void addYsmProjectileModelRow(String current, Consumer<String> onChange) {
		addYsmModelRow(current, onChange);
	}

	private void addYsmCatalogRow(String label, String current, Supplier<List<String>> options, Consumer<String> onChange) {
		EditBox editBox = addSuggestStringRow(label, YsmModelCatalogBridge.modelReference(current), options, onChange);
		catalogTargets.add(editBox);
		modelCatalogTargets.add(editBox);
		completionFolderFunctions.put(editBox, YsmModelCatalogBridge::parent);
		completionLabelFunctions.put(editBox, YsmModelCatalogBridge::leaf);
	}

	private void addYsmClipRow(Supplier<String> modelSupplier, String current, Consumer<String> onChange) {
		EditBox editBox = addSuggestStringRow(ysmLabel("action.clip"), current,
				() -> ysmClipOptions(modelSupplier.get()), onChange);
		catalogTargets.add(editBox);
		completionFolderFunctions.put(editBox, YsmModelCatalogBridge::animationGroup);
		completionLabelFunctions.put(editBox, Function.identity());
	}

	private void addYsmAnimationRows(YsmProjectileConfig config,
			Consumer<Function<YsmProjectileConfig, YsmProjectileConfig>> update) {
		addYsmClipRow(config::model, config.clip(), value -> update.accept(current -> current.withClip(value)));
		EditBox presetBox = addSuggestStringRow(ysmLabel("action.ysm_projectile.preset"), config.preset(),
				() -> YSMClientCompat.loadedPresetIds(config.model()), value -> update.accept(current -> current.withPreset(value)));
		catalogTargets.add(presetBox);
		addTextDisplayRow(ysmLabel("action.ysm_projectile.animation_priority"), ysmLabel("action.ysm_projectile.animation_priority_hint"));
	}

	private static List<String> ysmClipOptions(String model) {
		Set<String> options = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		if (model == null || model.isBlank()) return List.of();
		for (String hint : YSMClientCompat.loadedAnimationNames(model)) {
			if (hint != null && !hint.isBlank()) options.add(hint);
		}
		return List.copyOf(options);
	}

	private void buildShowSpellCardRows(ShowSpellCardAction action) {
		addStringOptionRow("Hand Origin", new String[]{"random", "left", "right"},
				new String[]{"Random Hand", "Left Hand", "Right Hand"}, action.hand().getSerializedName(), v ->
					notifySimple(old -> ((ShowSpellCardAction) old).withHand(
							ShowSpellCardAction.Hand.valueOf(v.toUpperCase(java.util.Locale.ROOT)))));
		addDoubleRow("Offset Right", action.offsetRight(), v -> notifySimple(old -> {
			var current = (ShowSpellCardAction) old;
			return current.withOffsets(v, current.offsetUp(), current.offsetForward());
		}));
		addDoubleRow("Offset Up", action.offsetUp(), v -> notifySimple(old -> {
			var current = (ShowSpellCardAction) old;
			return current.withOffsets(current.offsetRight(), v, current.offsetForward());
		}));
		addDoubleRow("Offset Forward", action.offsetForward(), v -> notifySimple(old -> {
			var current = (ShowSpellCardAction) old;
			return current.withOffsets(current.offsetRight(), current.offsetUp(), v);
		}));
		addDoubleRow("Held Scale", action.heldScale(), v -> notifySimple(old -> {
			var current = (ShowSpellCardAction) old;
			return current.withScales(v, current.displayScale());
		}));
		addDoubleRow("Display Scale", action.displayScale(), v -> notifySimple(old -> {
			var current = (ShowSpellCardAction) old;
			return current.withScales(current.heldScale(), v);
		}));
		var timeline = action.timeline();
		addIntRow("Hold Ticks", timeline.holdTicks(), v ->
				notifySimple(old -> ((ShowSpellCardAction) old).withTimeline(v, null, null)));
		addIntRow("Throw Ticks", timeline.throwTicks(), v ->
				notifySimple(old -> ((ShowSpellCardAction) old).withTimeline(null, v, null)));
		addIntRow("Float Ticks", timeline.floatTicks(), v ->
				notifySimple(old -> ((ShowSpellCardAction) old).withTimeline(null, null, v)));
		addDoubleRow("Radius", action.radius(), v ->
				notifySimple(old -> ((ShowSpellCardAction) old).withRadius(v)));
	}

	private static String ysmLabel(String key) {
		return SpellEditorLocalization.text("youkaishomecoming.spell_editor." + key);
	}

	private static String currentYsmModel(SpawnShooterAction action) {
		return action.ysmModel().isBlank() ? "" : action.ysmModel();
	}

	private static String[] ysmClearTargets() {
		return new String[]{"changed", "animation", "model", "texture", "model_texture", "all"};
	}

	private static String[] ysmClearTargetLabels() {
		return new String[]{"Changed fields", "Animation", "Model", "Texture", "Model + texture", "All fields"};
	}

	private static String normalizeYsmClearTarget(String value, String fallback) {
		if (value == null || value.isBlank()) {
			return fallback;
		}
		for (String target : ysmClearTargets()) {
			if (target.equals(value)) {
				return value;
			}
		}
		return fallback;
	}

	// --- Teleport Random rows ---

	private void buildTeleportRandomRows(TeleportRandomAction tra) {
		addDoubleRow("Max Dist", tra.maxDistance(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(v, t.minDistanceFactor(), t.distanceVariance(), t.attempts(), t.upwardBias(), t.playSound());
				}));
		addDoubleRow("Min Dist %", tra.minDistanceFactor(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(t.maxDistance(), v, t.distanceVariance(), t.attempts(), t.upwardBias(), t.playSound());
				}));
		addDoubleRow("Dist Var", tra.distanceVariance(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(t.maxDistance(), t.minDistanceFactor(), v, t.attempts(), t.upwardBias(), t.playSound());
				}));
		addIntRow("Attempts", tra.attempts(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(t.maxDistance(), t.minDistanceFactor(), t.distanceVariance(), v, t.upwardBias(), t.playSound());
				}));
		addBoolRow("Up Bias", tra.upwardBias(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(t.maxDistance(), t.minDistanceFactor(), t.distanceVariance(), t.attempts(), v, t.playSound());
				}));
		addBoolRow("Sound", tra.playSound(), v ->
				notifySimple(old -> {
					var t = (TeleportRandomAction) old;
					return new TeleportRandomAction(t.maxDistance(), t.minDistanceFactor(), t.distanceVariance(), t.attempts(), t.upwardBias(), v);
				}));
	}

	// --- SpawnShooter rows ---

	private void buildSpawnShooterRows(SpawnShooterAction ssa) {
		var overrides = MoverOverrideResolver.resolve(ssa.mover());
		addNumberRow("Count", ssa.count(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withCount(v), false));
		addNumberRow("Speed", ssa.speed(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withSpeed(v), false), MoverOverrideResolver.isLabelOverridden("Speed", overrides));
		addIntRow("Lifetime", ssa.lifetime(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withLifetime(v)));
		addIntRow("Health", ssa.health(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withHealth(v)));
		addFloatRow("Damage", ssa.damage(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withDamage(v)));
		addBoolRow("Targetable", ssa.targetable(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withTargetable(v), true));
		addBoolRow(shooterLabel("show_circle"), ssa.showCircle(), v ->
				notifySimple(old -> ((SpawnShooterAction) old).withShowCircle(v), true));
		if (ssa.showCircle()) addSpellCircleRow(ssa.circle(), v -> {
			ResourceLocation id = ResourceLocation.tryParse(v);
			if (id != null) {
				notifySimple(old -> ((SpawnShooterAction) old).withCircle(id), true);
			}
		});

		var facingModes = dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing.Mode.values();
		String[] facingValues = java.util.Arrays.stream(facingModes).map(Enum::name).toArray(String[]::new);
		String[] facingNames = java.util.Arrays.stream(facingModes)
				.map(mode -> shooterLabel("facing." + mode.name().toLowerCase(java.util.Locale.ROOT))).toArray(String[]::new);
		addStringOptionRow(shooterLabel("facing"), facingValues, facingNames, ssa.facing().mode().name(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withFacing(((SpawnShooterAction) old).facing().withMode(
						dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing.Mode.valueOf(value))), true));
		rows.get(rows.size() - 1).widget().setTooltip(Tooltip.create(Component.literal(shooterLabel("facing.help"))));
		if (ssa.facing().mode() == dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing.Mode.FIXED) {
			addNumberRow(shooterLabel("yaw"), ssa.facing().yaw(), value ->
					notifySimple(old -> ((SpawnShooterAction) old).withFacing(((SpawnShooterAction) old).facing().withYaw(value))),
					ssa.mover().isPresent(), EvaluationTiming.PROJECTILE_TICK);
			addNumberRow(shooterLabel("pitch"), ssa.facing().pitch(), value ->
					notifySimple(old -> ((SpawnShooterAction) old).withFacing(((SpawnShooterAction) old).facing().withPitch(value))),
					ssa.mover().isPresent(), EvaluationTiming.PROJECTILE_TICK);
		}

		addSectionHeader("Pattern");
		if (!isSectionCollapsed("Pattern")) {
			currentDepth++;
			addNumberRow("Angle", ssa.angleOffset(), v ->
					notifySimple(old -> ((SpawnShooterAction) old).withAngleOffset(v), false));
			addNumberRow("Spread", ssa.spread(), v ->
					notifySimple(old -> ((SpawnShooterAction) old).withSpread(v), false));
			addNumberRow("Elevation", ssa.elevation(), v ->
					notifySimple(old -> ((SpawnShooterAction) old).withElevation(v), false));
			addEnumRow("Pattern", PatternType.values(), ssa.pattern(), v ->
					notifySimple(old -> ((SpawnShooterAction) old).withPattern(v), true));
			if (ssa.pattern() == PatternType.SPHERE) {
				addBoolRow("Random Axis", ssa.randomAxis(), v ->
						notifySimple(old -> ((SpawnShooterAction) old).withRandomAxis(v), true));
			}
			if (ssa.pattern() == PatternType.NESTED_RING || ssa.pattern() == PatternType.GRID) {
				String label = ssa.pattern() == PatternType.GRID ? "Cols" : "Outer Cnt";
				NumberProvider outerProv = ssa.outerCount().orElse(NumberProvider.constant(1));
				addNumberRow(label, outerProv, v ->
						notifySimple(old -> ((SpawnShooterAction) old).withOuterCount(Optional.of(v)), false));
			}
			String currentAim = getAimModeType(ssa.aimMode());
			addStringCycleRow("Aim Mode", AIM_MODE_TYPES, currentAim, newType ->
					notifySimple(old -> ((SpawnShooterAction) old).withAimMode(createDefaultAimMode(newType)), true));
			if (ssa.pattern() == PatternType.NESTED_RING) {
				NumberProvider tiltProv = ssa.tiltAngle().orElse(NumberProvider.constant(0));
				addNumberRow("Axis Tilt", tiltProv, v ->
						notifySimple(old -> ((SpawnShooterAction) old).withTiltAngle(Optional.of(v)), false));
			} else if (ssa.tiltAngle().isPresent()) {
				addNumberRow("Tilt Angle", ssa.tiltAngle().get(), v ->
						notifySimple(old -> ((SpawnShooterAction) old).withTiltAngle(Optional.of(v)), false));
				addFullWidthButton("[Remove Tilt]", () ->
						notifySimple(old -> ((SpawnShooterAction) old).withTiltAngle(Optional.empty()), true));
			} else {
				addFullWidthButton("[+ Tilt Angle]", () ->
						notifySimple(old -> ((SpawnShooterAction) old).withTiltAngle(Optional.of(NumberProvider.constant(0))), true));
			}
			currentDepth--;
		}

		addSectionHeader("Group Rotation (post-origin/tilt)");
		if (!isSectionCollapsed("Group Rotation (post-origin/tilt)")) {
			currentDepth++;
			if (ssa.groupRotation().isPresent()) {
				var gr = ssa.groupRotation().get();
				addNumberRow("Rot X", gr.rotX(), v ->
						notifySimple(old -> {
							var s = (SpawnShooterAction) old;
							return s.withGroupRotation(Optional.of(new GroupRotation(v,
									s.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
									s.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0)))));
						}, false));
				addNumberRow("Rot Y", gr.rotY(), v ->
						notifySimple(old -> {
							var s = (SpawnShooterAction) old;
							return s.withGroupRotation(Optional.of(new GroupRotation(
									s.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
									v,
									s.groupRotation().map(GroupRotation::rotZ).orElse(NumberProvider.constant(0)))));
						}, false));
				addNumberRow("Rot Z", gr.rotZ(), v ->
						notifySimple(old -> {
							var s = (SpawnShooterAction) old;
							return s.withGroupRotation(Optional.of(new GroupRotation(
									s.groupRotation().map(GroupRotation::rotX).orElse(NumberProvider.constant(0)),
									s.groupRotation().map(GroupRotation::rotY).orElse(NumberProvider.constant(0)),
									v)));
						}, false));
				addFullWidthButton("[Remove Group Rotation]", () ->
						notifySimple(old -> ((SpawnShooterAction) old).withGroupRotation(Optional.empty()), true));
			} else {
				addFullWidthButton("[+ Group Rotation]", () ->
						notifySimple(old -> ((SpawnShooterAction) old).withGroupRotation(Optional.of(new GroupRotation(
								NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0)))), true));
			}
			currentDepth--;
		}

		addSectionHeader("Origin");
		if (!isSectionCollapsed("Origin")) {
			currentDepth++;
			addEnumSubsetRow("Origin", OriginConfig.OriginMode.editorValues(), ssa.origin().mode(), v -> {
				notifySimple(old -> {
					var s = (SpawnShooterAction) old;
					var newOrigin = new OriginConfig(v, s.origin().offsetX(), s.origin().offsetY(),
							s.origin().offsetZ(), s.origin().rotation());
					return s.withOrigin(newOrigin);
				}, true);
			});
			buildOriginOffsetRows(ssa.origin(), newOrigin ->
					notifySimple(old -> ((SpawnShooterAction) old).withOrigin(newOrigin), false), overrides);
			currentDepth--;
		}

		addSectionHeader("Mover");
		if (!isSectionCollapsed("Mover")) {
			currentDepth++;
			buildMoverRows(ssa.mover(),
					newMover -> notifySimple(old -> ((SpawnShooterAction) old).withMover(newMover), true),
					newMover -> notifySimple(old -> ((SpawnShooterAction) old).withMover(newMover), false));
			currentDepth--;
		}

		addSectionHeader("Advanced");
		if (!isSectionCollapsed("Advanced")) {
			currentDepth++;
			YsmProjectileConfig config = ssa.ysm();
			if (!config.enabled()) {
				addButtonRow(ysmLabel("action.ysm_projectile.enable"), () -> {
					String model = ysmPreviewModel.get();
					if (model.isBlank()) model = YsmModelCatalogBridge.modelIds().stream().findFirst().orElse("");
					String selectedModel = model;
					notifySimple(old -> ((SpawnShooterAction) old).withYsm(new YsmProjectileConfig(
							YsmProjectileConfig.ModelSource.FIXED, selectedModel, 1.0f, 8,
							YsmProjectileConfig.Fallback.YH, false)), true);
				});
				currentDepth--;
				return;
			}
			addYsmProjectileModelRow(YsmModelCatalogBridge.modelReference(config.model()), value ->
					notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withReference(value))));
			addYsmAnimationRows(config, update -> notifySimple(old -> ((SpawnShooterAction) old)
					.withYsm(update.apply(((SpawnShooterAction) old).ysm()))));
			addFloatRow(ysmLabel("action.ysm_projectile.model_scale"), config.modelScale(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withModelScale(value)), false));
			addFloatRow(ysmLabel("action.ysm_projectile.offset_forward"), config.offsetForward(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withOffsets(value, ((SpawnShooterAction) old).ysm().offsetRight(), ((SpawnShooterAction) old).ysm().offsetUp())), false));
			addFloatRow(ysmLabel("action.ysm_projectile.offset_right"), config.offsetRight(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withOffsets(((SpawnShooterAction) old).ysm().offsetForward(), value, ((SpawnShooterAction) old).ysm().offsetUp())), false));
			addFloatRow(ysmLabel("action.ysm_projectile.offset_up"), config.offsetUp(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withOffsets(((SpawnShooterAction) old).ysm().offsetForward(), ((SpawnShooterAction) old).ysm().offsetRight(), value)), false));
			addFloatRow(ysmLabel("action.ysm_projectile.pitch_offset"), config.pitchOffset(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withPitchOffset(value)), false));
			addFloatRow(ysmLabel("action.ysm_projectile.yaw_offset"), config.yawOffset(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withYawOffset(value)), false));
			addFloatRow(ysmLabel("action.ysm_projectile.tilt_offset"), config.tiltOffset(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withTiltOffset(value)), false));
			addIntRow(ysmLabel("action.ysm_projectile.max_instances"), config.maxInstances(), value ->
				notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withMaxInstances(value)), false));
			addBoolRow(ysmLabel("action.ysm_projectile.acknowledge_cost"), config.acknowledgeCost(), value ->
					notifySimple(old -> ((SpawnShooterAction) old).withYsm(((SpawnShooterAction) old).ysm()
							.withAcknowledgeCost(value))));
			addTextDisplayRow(ysmLabel("action.ysm_projectile.fallback"), ysmLabel("action.ysm_projectile.fallback_yh"));
			addTextDisplayRow(ysmLabel("action.ysm_projectile.model_source"), ysmLabel("action.ysm_projectile.source_fixed"));
			addButtonRow(ysmLabel("action.ysm_projectile.remove"), () ->
					notifySimple(old -> ((SpawnShooterAction) old).withYsm(YsmProjectileConfig.EMPTY)));
			currentDepth--;
		}
	}

	// --- Shared Origin/Mover row builders ---

	// Top-level mover types (includes "none" for removal and special types like attached)
	private static final String[] MOVER_TYPES = {"none", "acceleration", "deceleration", "rotate", "polar", "composite", "layered", "zero", "bezier", "multi_bezier", "spline", "formula", "orbital", "translate", "homing", "tracing", "attached", "attached_free_rot", "fixed_dir"};
	private static final String[] TRANSLATE_AIM_MODES = {"none", "target", "caster_to_target", "forward", "velocity", "fixed"};
	private static final String[] TRANSLATE_SPACE_MODES = {"world", "local"};

	/**
	 * Sub-mover types available inside composite segments, layered layers, and fixed_dir inner.
	 * This is the single source of truth — when adding a new mover type, add it here too.
	 * Excludes "none" (sub-movers must exist) and special types (attached/space) that don't
	 * make sense as sub-movers.
	 */
	private static final String[] SUB_MOVER_TYPES = {"acceleration", "deceleration", "rotate", "polar", "composite", "layered", "zero", "bezier", "multi_bezier", "spline", "formula", "orbital", "translate"};
	private static final String[] COMPOSITE_MOVER_TYPES = java.util.stream.Stream
			.concat(java.util.Arrays.stream(SUB_MOVER_TYPES), java.util.stream.Stream.of("tracing"))
			.toArray(String[]::new);

	/**
	 * Read the current mover config from currentAction (not from a stale build-time snapshot).
	 */
	private Optional<MoverConfig> getCurrentMover() {
		SpellAction action = SpellInitializationLinks.unwrap(currentAction);
		Optional<MoverConfig> mover;
		if (action instanceof FireDanmakuAction fda) mover = fda.mover();
		else if (action instanceof FireLaserAction fla) mover = fla.mover();
		else if (action instanceof FireTextDanmakuAction ftda) mover = ftda.mover();
		else if (action instanceof SpawnShooterAction ssa) mover = ssa.mover();
		else mover = Optional.empty();
		if (editingFixedDirInner && mover.isPresent()
				&& mover.get() instanceof MoverConfigs.FixedDirMoverConfig fixed) {
			return Optional.of(fixed.inner());
		}
		return mover;
	}

	/**
	 * Read the current origin config from currentAction (not from a stale build-time snapshot).
	 */
	private OriginConfig getCurrentOrigin() {
		SpellAction action = SpellInitializationLinks.unwrap(currentAction);
		if (action instanceof FireDanmakuAction fda) return fda.origin();
		if (action instanceof FireLaserAction fla) return fla.origin();
		if (action instanceof FireTextDanmakuAction ftda) return ftda.origin();
		if (action instanceof SpawnShooterAction ssa) return ssa.origin();
		if (action instanceof TeleportAction teleport) return teleport.destination();
		return OriginConfig.caster();
	}

	private void buildOriginOffsetRows(OriginConfig cfg, Consumer<OriginConfig> onChanged) {
		buildOriginOffsetRows(cfg, onChanged, java.util.Collections.emptySet());
	}

	private void buildOriginOffsetRows(OriginConfig cfg, Consumer<OriginConfig> onChanged, Set<MoverOverrideResolver.OverriddenParam> overrides) {
		addNumberRow("Off X", cfg.offsetX(), v -> {
			var cur = getCurrentOrigin();
			onChanged.accept(new OriginConfig(cur.mode(), v, cur.offsetY(), cur.offsetZ(), cur.rotation()));
		}, MoverOverrideResolver.isLabelOverridden("Off X", overrides), EvaluationTiming.SNAPSHOT);
		addNumberRow("Off Y", cfg.offsetY(), v -> {
			var cur = getCurrentOrigin();
			onChanged.accept(new OriginConfig(cur.mode(), cur.offsetX(), v, cur.offsetZ(), cur.rotation()));
		}, MoverOverrideResolver.isLabelOverridden("Off Y", overrides), EvaluationTiming.SNAPSHOT);
		addNumberRow("Off Z", cfg.offsetZ(), v -> {
			var cur = getCurrentOrigin();
			onChanged.accept(new OriginConfig(cur.mode(), cur.offsetX(), cur.offsetY(), v, cur.rotation()));
		}, MoverOverrideResolver.isLabelOverridden("Off Z", overrides), EvaluationTiming.SNAPSHOT);
		addNumberRow("Rot", cfg.rotation(), v -> {
			var cur = getCurrentOrigin();
			onChanged.accept(new OriginConfig(cur.mode(), cur.offsetX(), cur.offsetY(), cur.offsetZ(), v));
		}, false, EvaluationTiming.SNAPSHOT);
	}

	/**
	 * @param onTypeChanged  called when mover type is changed — triggers rebuild (new param rows)
	 * @param onParamChanged called when a mover parameter EditBox value changes — no rebuild (preserves focus)
	 */
	private void buildMoverRows(Optional<MoverConfig> moverOpt,
								Consumer<Optional<MoverConfig>> onTypeChanged,
								Consumer<Optional<MoverConfig>> onParamChanged) {
		buildMoverRows(moverOpt, onTypeChanged, onParamChanged, true);
	}

	private void buildAccelerationRows(
			String prefix,
			MoverConfigs.AccelerationConfig acc,
			Consumer<Optional<MoverConfigs.AccelerationConfig>> updater,
			Runnable onStructureChanged
	) {
		buildAccelerationRows(prefix, acc, () -> {
			MoverConfig current = getCurrentMover().orElse(null);
			return current instanceof MoverConfigs.AccelerationConfig live ? live : acc;
		}, updater, onStructureChanged);
	}

	private void buildAccelerationRows(
			String prefix,
			MoverConfigs.AccelerationConfig acc,
			Supplier<MoverConfigs.AccelerationConfig> currentSupplier,
			Consumer<Optional<MoverConfigs.AccelerationConfig>> updater,
			Runnable onStructureChanged
	) {
		String space = acc.space().orElse("world");
		boolean isLocal = "local".equalsIgnoreCase(space);

		addStringOptionRow(prefix + "Space", new String[]{"world", "local"}, new String[]{"World", "Local"}, space, s -> {
			var current = currentSupplier.get();
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), current.y(), current.z(), current.terminalVx(), current.terminalVy(), current.terminalVz(), Optional.of(s))));
			if (onStructureChanged != null) onStructureChanged.run();
		});

		String xLabel = isLocal ? "Forward" : "X";
		String yLabel = isLocal ? "Right" : "Y";
		String zLabel = isLocal ? "Up" : "Z";

		// Axis X
		addNumberRow(prefix + "Acc " + xLabel, acc.x(), v -> {
			var current = currentSupplier.get();
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					v, current.y(), current.z(), current.terminalVx(), current.terminalVy(), current.terminalVz(), current.space())));
		}, EvaluationTiming.SNAPSHOT);
		addBooleanRow(prefix + "Limit " + xLabel, acc.terminalVx().isPresent(), enable -> {
			var current = currentSupplier.get();
			double defaultVal = current.x() instanceof NumberProviders.Constant c && c.value() < 0 ? -0.8 : 0.8;
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), current.y(), current.z(), enable ? Optional.of(NumberProvider.constant(defaultVal)) : Optional.empty(),
					current.terminalVy(), current.terminalVz(), current.space())));
			if (onStructureChanged != null) onStructureChanged.run();
		});
		if (acc.terminalVx().isPresent()) {
			addNumberRow(prefix + "  Term " + xLabel, acc.terminalVx().get(), v -> {
				var current = currentSupplier.get();
				updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
						current.x(), current.y(), current.z(), Optional.of(v), current.terminalVy(), current.terminalVz(), current.space())));
			}, EvaluationTiming.SNAPSHOT);
		}

		// Axis Y
		addNumberRow(prefix + "Acc " + yLabel, acc.y(), v -> {
			var current = currentSupplier.get();
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), v, current.z(), current.terminalVx(), current.terminalVy(), current.terminalVz(), current.space())));
		}, EvaluationTiming.SNAPSHOT);
		addBooleanRow(prefix + "Limit " + yLabel, acc.terminalVy().isPresent(), enable -> {
			var current = currentSupplier.get();
			double defaultVal = current.y() instanceof NumberProviders.Constant c && c.value() < 0 ? -0.8 : 0.8;
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), current.y(), current.z(), current.terminalVx(),
					enable ? Optional.of(NumberProvider.constant(defaultVal)) : Optional.empty(),
					current.terminalVz(), current.space())));
			if (onStructureChanged != null) onStructureChanged.run();
		});
		if (acc.terminalVy().isPresent()) {
			addNumberRow(prefix + "  Term " + yLabel, acc.terminalVy().get(), v -> {
				var current = currentSupplier.get();
				updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
						current.x(), current.y(), current.z(), current.terminalVx(), Optional.of(v), current.terminalVz(), current.space())));
			}, EvaluationTiming.SNAPSHOT);
		}

		// Axis Z
		addNumberRow(prefix + "Acc " + zLabel, acc.z(), v -> {
			var current = currentSupplier.get();
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), current.y(), v, current.terminalVx(), current.terminalVy(), current.terminalVz(), current.space())));
		}, EvaluationTiming.SNAPSHOT);
		addBooleanRow(prefix + "Limit " + zLabel, acc.terminalVz().isPresent(), enable -> {
			var current = currentSupplier.get();
			double defaultVal = current.z() instanceof NumberProviders.Constant c && c.value() < 0 ? -0.8 : 0.8;
			updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
					current.x(), current.y(), current.z(), current.terminalVx(), current.terminalVy(),
					enable ? Optional.of(NumberProvider.constant(defaultVal)) : Optional.empty(),
					current.space())));
			if (onStructureChanged != null) onStructureChanged.run();
		});
		if (acc.terminalVz().isPresent()) {
			addNumberRow(prefix + "  Term " + zLabel, acc.terminalVz().get(), v -> {
				var current = currentSupplier.get();
				updater.accept(Optional.of(new MoverConfigs.AccelerationConfig(
						current.x(), current.y(), current.z(), current.terminalVx(), current.terminalVy(), Optional.of(v), current.space())));
			}, EvaluationTiming.SNAPSHOT);
		}
	}

	/**
	 * Render mover controls. The type row can be omitted when the method is used
	 * to render the controls for a fixed_dir inner mover.
	 */
	private void buildMoverRows(Optional<MoverConfig> moverOpt,
								Consumer<Optional<MoverConfig>> onTypeChanged,
								Consumer<Optional<MoverConfig>> onParamChanged,
								boolean includeTypeSelector) {
		String currentType = getMoverType(moverOpt);
		if (includeTypeSelector) {
			addStringCycleRow("Mover", MOVER_TYPES, currentType, newType -> {
				onTypeChanged.accept(createDefaultMover(newType));
			});
		}

		if (moverOpt.isPresent()) {
			MoverConfig cfg = moverOpt.get();
			if (cfg instanceof MoverConfigs.AccelerationConfig acc) {
				buildAccelerationRows("", acc,
						updated -> onParamChanged.accept(updated.map(a -> a)),
						() -> onTypeChanged.accept(getCurrentMover()));
			} else if (cfg instanceof MoverConfigs.DecelerationConfig dc) {
				addNumberRow("Factor", dc.factor(), v ->
						onParamChanged.accept(Optional.of(new MoverConfigs.DecelerationConfig(v))), EvaluationTiming.SNAPSHOT);
			} else if (cfg instanceof MoverConfigs.RotateConfig rot) {
				addNumberRow("Deg/tick", rot.degreesPerTick(), v ->
						onParamChanged.accept(Optional.of(new MoverConfigs.RotateConfig(v))), EvaluationTiming.SNAPSHOT);
			} else if (cfg instanceof MoverConfigs.PolarMoverConfig polar) {
				addNumberRow("Radius", polar.radius(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
						onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
								v, p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel())));
					}
				}, EvaluationTiming.SNAPSHOT);
				addNumberRow("Rad Spd", polar.radialSpeed(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
						onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
								p.radius(), v, p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel())));
					}
				}, EvaluationTiming.SNAPSHOT);
				addNumberRow("Ang Spd", polar.angularSpeed(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
						onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
								p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), v, p.angularAccel())));
					}
				}, EvaluationTiming.SNAPSHOT);
			addNumberRow("Init Ang", polar.initialAngle(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
					onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), v, p.angularSpeed(), p.angularAccel())));
				}
			}, EvaluationTiming.SNAPSHOT);
			addNumberRow("Rad Acc", polar.radialAccel(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
					onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), v, p.initialAngle(), p.angularSpeed(), p.angularAccel())));
				}
			}, EvaluationTiming.SNAPSHOT);
			addNumberRow("Ang Acc", polar.angularAccel(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.PolarMoverConfig p) {
					onParamChanged.accept(Optional.of(new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), v)));
				}
			}, EvaluationTiming.SNAPSHOT);
		} else if (cfg instanceof MoverConfigs.CompositeMoverConfig comp) {
			// Display segment count and per-segment editors
			addStringRow("Segments", String.valueOf(comp.segments().size()), v -> {});
			for (int si = 0; si < comp.segments().size(); si++) {
				var seg = comp.segments().get(si);
				final int segIdx = si;
				String segLabel = "Seg " + (si + 1) + " [" + getMoverType(Optional.of(seg.mover())) + "]";
				addSectionHeader(segLabel);
				if (!isSectionCollapsed(segLabel)) {
					currentDepth++;
					addNumberRow("Seg " + (si + 1) + " Dur", seg.duration(), v -> {
						var cur = getCurrentMover();
						if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
							var segs = new java.util.ArrayList<>(c.segments());
							if (segIdx < segs.size()) {
								segs.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(v, segs.get(segIdx).mover()));
								onParamChanged.accept(Optional.of(new MoverConfigs.CompositeMoverConfig(segs)));
							}
						}
					});
				// Show sub-mover type as cycle selector
				String subType = getMoverType(Optional.of(seg.mover()));
				addStringCycleRow("  Type", COMPOSITE_MOVER_TYPES, subType, newSubType -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
						var segs = new java.util.ArrayList<>(c.segments());
						if (segIdx < segs.size()) {
							var newMover = createDefaultMover(newSubType);
							if (newMover.isPresent()) {
								segs.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(segs.get(segIdx).duration(), newMover.get()));
								onTypeChanged.accept(Optional.of(new MoverConfigs.CompositeMoverConfig(segs)));
							}
						}
					}
				});
				// Inline sub-mover parameters
				buildCompositeSegmentParams(seg.mover(), segIdx, onTypeChanged, onParamChanged);
				currentDepth--;
				} // end if (!isSectionCollapsed)
			}
			// Add/Remove segment buttons
			addFullWidthButton("[+] Add Segment", () -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
					var segs = new java.util.ArrayList<>(c.segments());
					segs.add(new MoverConfigs.CompositeMoverConfig.Segment(20, new MoverConfigs.ZeroMoverConfig()));
					onTypeChanged.accept(Optional.of(new MoverConfigs.CompositeMoverConfig(segs)));
				}
			});
			if (comp.segments().size() > 1) {
				addFullWidthButton("[-] Remove Last Segment", () -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
						var segs = new java.util.ArrayList<>(c.segments());
						if (segs.size() > 1) {
							segs.remove(segs.size() - 1);
							onTypeChanged.accept(Optional.of(new MoverConfigs.CompositeMoverConfig(segs)));
						}
					}
				});
			}
		} else if (cfg instanceof MoverConfigs.LayeredMoverConfig layered) {
			// Display layer count and per-layer editors
			addStringRow("Layers", String.valueOf(layered.layers().size()), v -> {});
			for (int li = 0; li < layered.layers().size(); li++) {
				var layerCfg = layered.layers().get(li);
				final int layerIdx = li;
				String layerLabel = "Layer " + (li + 1) + " [" + getMoverType(Optional.of(layerCfg)) + "]";
				addSectionHeader(layerLabel);
				if (!isSectionCollapsed(layerLabel)) {
					currentDepth++;
					// Show sub-mover type as cycle selector
					String subType = getMoverType(Optional.of(layerCfg));
					// Allow nesting: composite and layered can contain each other
					String[] layerTypes = SUB_MOVER_TYPES;
					addStringCycleRow("  L" + (li + 1) + " Type", layerTypes, subType, newSubType -> {
						var cur = getCurrentMover();
						if (cur.isPresent() && cur.get() instanceof MoverConfigs.LayeredMoverConfig lm) {
							var layers = new java.util.ArrayList<>(lm.layers());
							if (layerIdx < layers.size()) {
								var newMover = createDefaultMover(newSubType);
								if (newMover.isPresent()) {
									layers.set(layerIdx, newMover.get());
									onTypeChanged.accept(Optional.of(new MoverConfigs.LayeredMoverConfig(layers)));
								}
							}
						}
					});
					// Inline sub-mover parameters
					buildLayeredLayerParams(layerCfg, layerIdx, onTypeChanged, onParamChanged);
					currentDepth--;
				} // end if (!isSectionCollapsed)
			}
			// Add/Remove layer buttons
			addFullWidthButton("[+] Add Layer", () -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.LayeredMoverConfig lm) {
					var layers = new java.util.ArrayList<>(lm.layers());
					layers.add(new MoverConfigs.ZeroMoverConfig());
					onTypeChanged.accept(Optional.of(new MoverConfigs.LayeredMoverConfig(layers)));
				}
			});
			if (layered.layers().size() > 1) {
				addFullWidthButton("[-] Remove Last Layer", () -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.LayeredMoverConfig lm) {
						var layers = new java.util.ArrayList<>(lm.layers());
						if (layers.size() > 1) {
							layers.remove(layers.size() - 1);
							onTypeChanged.accept(Optional.of(new MoverConfigs.LayeredMoverConfig(layers)));
						}
					}
				});
			}
		} else if (cfg instanceof MoverConfigs.BezierMoverConfig bez) {
				addNumberRow("CP1 Fwd", bez.cp1Forward(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								v, b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("CP1 Right", bez.cp1Right(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), v, b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("CP1 Up", bez.cp1Up(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), v, b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("CP2 Fwd", bez.cp2Forward(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), v, b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("CP2 Right", bez.cp2Right(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), v, b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("CP2 Up", bez.cp2Up(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), v,
								b.endForward(), b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("End Fwd", bez.endForward(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								v, b.endRight(), b.endUp(), b.duration())));
					}
				});
				addNumberRow("End Right", bez.endRight(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), v, b.endUp(), b.duration())));
					}
				});
				addNumberRow("End Up", bez.endUp(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), v, b.duration())));
					}
				});
				addNumberRow("Duration", bez.duration(), v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.BezierMoverConfig b) {
						onParamChanged.accept(Optional.of(new MoverConfigs.BezierMoverConfig(
								b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(),
								b.endForward(), b.endRight(), b.endUp(), v)));
					}
				});
		} else if (cfg instanceof MoverConfigs.MultiBezierMoverConfig mb) {
			// Multi-segment bezier: show per-segment editors with add/remove
			addStringRow("Segments", String.valueOf(mb.segments().size()), v -> {});
			for (int si = 0; si < mb.segments().size(); si++) {
				var seg = mb.segments().get(si);
				final int segIdx = si;
				addStringRow("--- Seg " + (si + 1), "---", v -> {});
				addNumberRow("  CP1 Fwd", seg.cp1Forward(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(v, s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  CP1 Rt", seg.cp1Right(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), v, s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  CP1 Up", seg.cp1Up(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), v, s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  CP2 Fwd", seg.cp2Forward(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), v, s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  CP2 Rt", seg.cp2Right(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), v, s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  CP2 Up", seg.cp2Up(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), v, s.endForward(), s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  End Fwd", seg.endForward(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), v, s.endRight(), s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  End Rt", seg.endRight(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), v, s.endUp(), s.duration()), onParamChanged); });
				addNumberRow("  End Up", seg.endUp(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), v, s.duration()), onParamChanged); });
				addNumberRow("  Duration", seg.duration(), v -> { var s = getMultiBezierSegment(segIdx); if (s != null) updateMultiBezierSegment(segIdx, new MoverConfigs.MultiBezierMoverConfig.BezierSegment(s.cp1Forward(), s.cp1Right(), s.cp1Up(), s.cp2Forward(), s.cp2Right(), s.cp2Up(), s.endForward(), s.endRight(), s.endUp(), v), onParamChanged); });
			}
			addFullWidthButton("[+] Add Bezier Segment", () -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.MultiBezierMoverConfig m) {
					var segs = new java.util.ArrayList<>(m.segments());
					segs.add(new MoverConfigs.MultiBezierMoverConfig.BezierSegment(5, 3, 0, 10, -3, 0, 15, 0, 0, 40));
					onTypeChanged.accept(Optional.of(new MoverConfigs.MultiBezierMoverConfig(segs)));
				}
			});
			if (mb.segments().size() > 1) {
				addFullWidthButton("[-] Remove Last Segment", () -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.MultiBezierMoverConfig m) {
						var segs = new java.util.ArrayList<>(m.segments());
						if (segs.size() > 1) {
							segs.remove(segs.size() - 1);
							onTypeChanged.accept(Optional.of(new MoverConfigs.MultiBezierMoverConfig(segs)));
						}
					}
				});
			}
		} else if (cfg instanceof MoverConfigs.SplineMoverConfig sp) {
			// Spline: waypoints list + duration + closed toggle
			addNumberRow("Duration", sp.duration(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
					onParamChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(s.waypoints(), v, s.closed())));
				}
			});
			addBoolRow("Closed", sp.closed(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
					onTypeChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(s.waypoints(), s.duration(), v)));
				}
			});
			addStringRow("Points", String.valueOf(sp.waypoints().size()), v -> {});
			for (int wi = 0; wi < sp.waypoints().size(); wi++) {
				var wp = sp.waypoints().get(wi);
				final int wpIdx = wi;
				addDoubleRow("P" + (wi + 1) + " Fwd", wp[0], v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
						var wps = new java.util.ArrayList<>(s.waypoints());
						if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{v, wps.get(wpIdx)[1], wps.get(wpIdx)[2]}); }
						onParamChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed())));
					}
				});
				addDoubleRow("P" + (wi + 1) + " Rt", wp[1], v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
						var wps = new java.util.ArrayList<>(s.waypoints());
						if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{wps.get(wpIdx)[0], v, wps.get(wpIdx)[2]}); }
						onParamChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed())));
					}
				});
				addDoubleRow("P" + (wi + 1) + " Up", wp[2], v -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
						var wps = new java.util.ArrayList<>(s.waypoints());
						if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{wps.get(wpIdx)[0], wps.get(wpIdx)[1], v}); }
						onParamChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed())));
					}
				});
			}
			addFullWidthButton("[+] Add Waypoint", () -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
					var wps = new java.util.ArrayList<>(s.waypoints());
					wps.add(new double[]{5, 0, 0});
					onTypeChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed())));
				}
			});
			if (sp.waypoints().size() > 2) {
				addFullWidthButton("[-] Remove Last Waypoint", () -> {
					var cur = getCurrentMover();
					if (cur.isPresent() && cur.get() instanceof MoverConfigs.SplineMoverConfig s) {
						var wps = new java.util.ArrayList<>(s.waypoints());
						if (wps.size() > 2) { wps.remove(wps.size() - 1); }
						onTypeChanged.accept(Optional.of(new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed())));
					}
				});
			}
		} else if (cfg instanceof MoverConfigs.FormulaMoverConfig fm) {
			// Formula mover: three expression strings for x/y/z + base speed
			addNumberRow("Speed", fm.speed(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.FormulaMoverConfig f) {
					onParamChanged.accept(Optional.of(new MoverConfigs.FormulaMoverConfig(f.x(), f.y(), f.z(), v)));
				}
			}, EvaluationTiming.SNAPSHOT);
			addStringRow("X (fwd)", fm.x(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.FormulaMoverConfig f) {
					onParamChanged.accept(Optional.of(new MoverConfigs.FormulaMoverConfig(v, f.y(), f.z(), f.speed())));
				}
			}, EvaluationTiming.MIXED);
			addStringRow("Y (right)", fm.y(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.FormulaMoverConfig f) {
					onParamChanged.accept(Optional.of(new MoverConfigs.FormulaMoverConfig(f.x(), v, f.z(), f.speed())));
				}
			}, EvaluationTiming.MIXED);
			addStringRow("Z (up)", fm.z(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.FormulaMoverConfig f) {
					onParamChanged.accept(Optional.of(new MoverConfigs.FormulaMoverConfig(f.x(), f.y(), v, f.speed())));
				}
			}, EvaluationTiming.MIXED);
		} else if (cfg instanceof MoverConfigs.OrbitalMoverConfig orb) {
			// Orbital mover: angular_speed, radius formula, drift formula
			addNumberRow("Ang Spd (°/t)", orb.angularSpeed(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.OrbitalMoverConfig o) {
					onParamChanged.accept(Optional.of(new MoverConfigs.OrbitalMoverConfig(v, o.radius(), o.drift())));
				}
			});
			addStringRow("Radius", orb.radius(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.OrbitalMoverConfig o) {
					onParamChanged.accept(Optional.of(new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), v, o.drift())));
				}
			});
			addStringRow("Drift", orb.drift(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.OrbitalMoverConfig o) {
					onParamChanged.accept(Optional.of(new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), o.radius(), v)));
				}
			});
		} else if (cfg instanceof MoverConfigs.TranslateMoverConfig tr) {
			// Translate mover: launch-time aim plus formula offsets. Local offsets use
			// the post-group-rotation forward/right/up frame captured at emission.
			addStringCycleRow("Space", TRANSLATE_SPACE_MODES, tr.space(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onTypeChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), t.aim(), v)));
				}
			});
			addStringCycleRow("Aim", TRANSLATE_AIM_MODES, tr.aim(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onTypeChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), v, t.space())));
				}
			});
			addNumberRow("Speed", tr.speed(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onParamChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), v, t.aim(), t.space())));
				}
			});
			String xLabel = "local".equalsIgnoreCase(tr.space()) ? "X (fwd)" : "X (east)";
			String yLabel = "local".equalsIgnoreCase(tr.space()) ? "Y (right)" : "Y (up)";
			String zLabel = "local".equalsIgnoreCase(tr.space()) ? "Z (up)" : "Z (south)";
			addStringRow(xLabel, tr.x(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onParamChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(v, t.y(), t.z(), t.speed(), t.aim(), t.space())));
				}
			}, EvaluationTiming.MIXED);
			addStringRow(yLabel, tr.y(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onParamChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(t.x(), v, t.z(), t.speed(), t.aim(), t.space())));
				}
			}, EvaluationTiming.MIXED);
			addStringRow(zLabel, tr.z(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.TranslateMoverConfig t) {
					onParamChanged.accept(Optional.of(new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), v, t.speed(), t.aim(), t.space())));
				}
			}, EvaluationTiming.MIXED);
		} else if (cfg instanceof MoverConfigs.TracingConfig tracing) {
			buildTracingRows("", tracing, () -> getCurrentMover().orElse(null),
					updated -> onParamChanged.accept(Optional.of(updated)),
					updated -> onTypeChanged.accept(Optional.of(updated)));
		} else if (cfg instanceof MoverConfigs.HomingMoverConfig homing) {
			addNumberRow("Speed", homing.speed(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.HomingMoverConfig h) {
					onParamChanged.accept(Optional.of(new MoverConfigs.HomingMoverConfig(v, h.turnRate(), h.delay())));
				}
			});
			addNumberRow("Turn °/t", homing.turnRate(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.HomingMoverConfig h) {
					onParamChanged.accept(Optional.of(new MoverConfigs.HomingMoverConfig(h.speed(), v, h.delay())));
				}
			});
			addNumberRow("Delay", homing.delay(), v -> {
				var cur = getCurrentMover();
				if (cur.isPresent() && cur.get() instanceof MoverConfigs.HomingMoverConfig h) {
					onParamChanged.accept(Optional.of(new MoverConfigs.HomingMoverConfig(h.speed(), h.turnRate(), v)));
				}
			});
		} else if (cfg instanceof MoverConfigs.AttachedMoverConfig) {
			// No parameters; show a hint
			addStringRow("Mode", "Locks pos to owner", v -> {});
		} else if (cfg instanceof MoverConfigs.AttachedFreeRotMoverConfig) {
			addStringRow("Mode", "Locks pos+facing to owner", v -> {});
		} else if (cfg instanceof MoverConfigs.FixedDirMoverConfig fdm) {
			// fixed_dir wraps an inner mover. Render both its type and the full inner
			// parameter editor so the wrapper is usable without hand-editing JSON.
			String innerType = getMoverType(Optional.of(fdm.inner()));
			String[] innerTypes = SUB_MOVER_TYPES;
			addStringCycleRow("Inner", innerTypes, innerType, newType -> {
				var newInner = createDefaultMover(newType);
				if (newInner.isPresent()) {
					onTypeChanged.accept(Optional.of(new MoverConfigs.FixedDirMoverConfig(newInner.get())));
				}
			});
			editingFixedDirInner = true;
			currentDepth++;
			buildMoverRows(Optional.of(fdm.inner()),
					inner -> onTypeChanged.accept(inner.map(value -> new MoverConfigs.FixedDirMoverConfig(value))),
					inner -> onParamChanged.accept(inner.map(value -> new MoverConfigs.FixedDirMoverConfig(value))),
					false);
			currentDepth--;
		}
		}
	}

	private static String getMoverType(Optional<MoverConfig> mover) {
		if (mover.isEmpty()) return "none";
		MoverConfig cfg = mover.get();
		if (cfg instanceof MoverConfigs.AccelerationConfig) return "acceleration";
		if (cfg instanceof MoverConfigs.DecelerationConfig) return "deceleration";
		if (cfg instanceof MoverConfigs.RotateConfig) return "rotate";
		if (cfg instanceof MoverConfigs.PolarMoverConfig) return "polar";
		if (cfg instanceof MoverConfigs.CompositeMoverConfig) return "composite";
		if (cfg instanceof MoverConfigs.LayeredMoverConfig) return "layered";
		if (cfg instanceof MoverConfigs.ZeroMoverConfig) return "zero";
		if (cfg instanceof MoverConfigs.BezierMoverConfig) return "bezier";
		if (cfg instanceof MoverConfigs.MultiBezierMoverConfig) return "multi_bezier";
		if (cfg instanceof MoverConfigs.SplineMoverConfig) return "spline";
		if (cfg instanceof MoverConfigs.FormulaMoverConfig) return "formula";
		if (cfg instanceof MoverConfigs.OrbitalMoverConfig) return "orbital";
		if (cfg instanceof MoverConfigs.TranslateMoverConfig) return "translate";
		if (cfg instanceof MoverConfigs.TracingConfig) return "tracing";
		if (cfg instanceof MoverConfigs.HomingMoverConfig) return "homing";
		if (cfg instanceof MoverConfigs.AttachedMoverConfig) return "attached";
		if (cfg instanceof MoverConfigs.AttachedFreeRotMoverConfig) return "attached_free_rot";
		if (cfg instanceof MoverConfigs.FixedDirMoverConfig) return "fixed_dir";
		return "none";
	}

	private static Optional<MoverConfig> createDefaultMover(String type) {
		return switch (type) {
			case "acceleration" -> Optional.of(new MoverConfigs.AccelerationConfig(new net.minecraft.world.phys.Vec3(0, -0.05, 0)));
			case "deceleration" -> Optional.of(new MoverConfigs.DecelerationConfig(0.06));
			case "rotate" -> Optional.of(new MoverConfigs.RotateConfig(5.0));
			case "polar" -> Optional.of(new MoverConfigs.PolarMoverConfig(5.0, 0, 0, 0, 10.0, 0));
			case "composite" -> Optional.of(new MoverConfigs.CompositeMoverConfig(List.of(
					new MoverConfigs.CompositeMoverConfig.Segment(20, new MoverConfigs.AccelerationConfig(new net.minecraft.world.phys.Vec3(0, 0, 0))),
					new MoverConfigs.CompositeMoverConfig.Segment(20, new MoverConfigs.ZeroMoverConfig())
			)));
			case "layered" -> Optional.of(new MoverConfigs.LayeredMoverConfig(List.of(
					new MoverConfigs.AccelerationConfig(new net.minecraft.world.phys.Vec3(0, 0, 0)),
					new MoverConfigs.PolarMoverConfig(0, 0.3, -0.01, 0, 8.0, 0)
			)));
			case "zero" -> Optional.of(new MoverConfigs.ZeroMoverConfig());
			case "bezier" -> Optional.of(new MoverConfigs.BezierMoverConfig(5, 3, 0, 10, -3, 0, 15, 0, 0, 40));
			case "multi_bezier" -> Optional.of(new MoverConfigs.MultiBezierMoverConfig(List.of(
					new MoverConfigs.MultiBezierMoverConfig.BezierSegment(5, 3, 0, 10, -3, 0, 15, 0, 0, 40)
			)));
			case "spline" -> Optional.of(new MoverConfigs.SplineMoverConfig(List.of(
					new double[]{5, 5, 0},
					new double[]{5, -5, 0},
					new double[]{-5, -5, 0},
					new double[]{-5, 5, 0}
			), 60, true));
			case "formula" -> Optional.of(new MoverConfigs.FormulaMoverConfig(
					"0", "3 * sin_rad(tick * 0.15)", "3 * cos_rad(tick * 0.15)", 0.3));
			case "orbital" -> Optional.of(new MoverConfigs.OrbitalMoverConfig(5.0, "3 * sin_rad(tick * 0.05)", "0"));
			case "translate" -> Optional.of(new MoverConfigs.TranslateMoverConfig("0", "0", "0", 0.3, "target"));
			case "tracing" -> Optional.of(new MoverConfigs.TracingConfig(NumberProvider.constant(0.45)));
			case "homing" -> Optional.of(new MoverConfigs.HomingMoverConfig(0.45, 6.0, 8));
			case "attached" -> Optional.of(new MoverConfigs.AttachedMoverConfig());
			case "attached_free_rot" -> Optional.of(new MoverConfigs.AttachedFreeRotMoverConfig());
			case "fixed_dir" -> Optional.of(new MoverConfigs.FixedDirMoverConfig(new MoverConfigs.ZeroMoverConfig()));
			default -> Optional.empty();
		};
	}

	/**
	 * Render inline parameter rows for a sub-mover within a CompositeMover segment.
	 */
	private void buildCompositeSegmentParams(MoverConfig subCfg, int segIdx,
											Consumer<Optional<MoverConfig>> onTypeChanged,
											Consumer<Optional<MoverConfig>> onParamChanged) {
		if (subCfg instanceof MoverConfigs.TracingConfig tracing) {
			buildTracingRows("  ", tracing, () -> getCompositeSegmentMover(segIdx),
					updated -> updateCompositeSegment(segIdx, updated, onParamChanged),
					updated -> updateCompositeSegment(segIdx, updated, onTypeChanged));
		} else if (subCfg instanceof MoverConfigs.AccelerationConfig acc) {
			buildAccelerationRows("  ", acc,
					() -> {
						MoverConfig current = getCompositeSegmentMover(segIdx);
						return current instanceof MoverConfigs.AccelerationConfig live ? live : acc;
					},
					updated -> updateCompositeSegment(segIdx, updated.get(), onParamChanged),
					() -> onTypeChanged.accept(getCurrentMover()));
		} else if (subCfg instanceof MoverConfigs.DecelerationConfig dc) {
			addNumberRow("  Factor", dc.factor(), v -> updateCompositeSegment(segIdx,
					new MoverConfigs.DecelerationConfig(v), onParamChanged));
		} else if (subCfg instanceof MoverConfigs.RotateConfig rot) {
			addNumberRow("  Deg/t", rot.degreesPerTick(), v -> updateCompositeSegment(segIdx,
					new MoverConfigs.RotateConfig(v), onParamChanged));
		} else if (subCfg instanceof MoverConfigs.PolarMoverConfig polar) {
			addNumberRow("  Radius", polar.radius(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							v, p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Rad Spd", polar.radialSpeed(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), v, p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Ang Spd", polar.angularSpeed(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), v, p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Init Ang", polar.initialAngle(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), v, p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Rad Acc", polar.radialAccel(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), v, p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Ang Acc", polar.angularAccel(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateCompositeSegment(segIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), v), onParamChanged);
				}
			});
		} else if (subCfg instanceof MoverConfigs.BezierMoverConfig bez) {
			buildNestedBezierParams(bez, segIdx, true, onParamChanged);
		} else if (subCfg instanceof MoverConfigs.FormulaMoverConfig fm) {
			buildNestedFormulaParams(fm, segIdx, true, onParamChanged);
		} else if (subCfg instanceof MoverConfigs.SplineMoverConfig sp) {
			buildNestedSplineParams(sp, segIdx, true, onTypeChanged, onParamChanged);
		} else if (subCfg instanceof MoverConfigs.CompositeMoverConfig || subCfg instanceof MoverConfigs.LayeredMoverConfig) {
			// Recursive: render nested mover using the full mover editor at increased depth
			buildNestedMoverRows(Optional.of(subCfg), segIdx, true, onTypeChanged, onParamChanged);
		} else if (subCfg instanceof MoverConfigs.OrbitalMoverConfig orb) {
			addNumberRow("  Ang Spd", orb.angularSpeed(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateCompositeSegment(segIdx, new MoverConfigs.OrbitalMoverConfig(v, o.radius(), o.drift()), onParamChanged);
				}
			});
			addStringRow("  Radius", orb.radius(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateCompositeSegment(segIdx, new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), v, o.drift()), onParamChanged);
				}
			});
			addStringRow("  Drift", orb.drift(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateCompositeSegment(segIdx, new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), o.radius(), v), onParamChanged);
				}
			});
		} else if (subCfg instanceof MoverConfigs.TranslateMoverConfig tr) {
			addStringCycleRow("  Space", TRANSLATE_SPACE_MODES, tr.space(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), t.aim(), v), onTypeChanged);
				}
			});
			addStringCycleRow("  Aim", TRANSLATE_AIM_MODES, tr.aim(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), v, t.space()), onTypeChanged);
				}
			});
			addNumberRow("  Speed", tr.speed(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), v, t.aim(), t.space()), onParamChanged);
				}
			});
			String xLabel = "local".equalsIgnoreCase(tr.space()) ? "  X (fwd)" : "  X (east)";
			String yLabel = "local".equalsIgnoreCase(tr.space()) ? "  Y (right)" : "  Y (up)";
			String zLabel = "local".equalsIgnoreCase(tr.space()) ? "  Z (up)" : "  Z (south)";
			addStringRow(xLabel, tr.x(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(v, t.y(), t.z(), t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
			addStringRow(yLabel, tr.y(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(t.x(), v, t.z(), t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
			addStringRow(zLabel, tr.z(), v -> {
				MoverConfig current = getCompositeSegmentMover(segIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateCompositeSegment(segIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), v, t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
		}
		// ZeroMoverConfig has no params
	}

	/**
	 * Read the current sub-mover for a specific segment from the live currentAction state.
	 * Returns null if the segment doesn't exist or the mover is not composite.
	 */
	private MoverConfig getCompositeSegmentMover(int segIdx) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
			if (segIdx < c.segments().size()) {
				return c.segments().get(segIdx).mover();
			}
		}
		return null;
	}

	private void updateNestedCompositeSegment(int parentIdx, boolean parentIsComposite, int segIdx, MoverConfig mover,
											  Consumer<Optional<MoverConfig>> change) {
		MoverConfig parent = parentIsComposite ? getCompositeSegmentMover(parentIdx) : getLayeredLayerMover(parentIdx);
		if (parent instanceof MoverConfigs.CompositeMoverConfig composite && segIdx < composite.segments().size()) {
			var segments = new ArrayList<>(composite.segments());
			segments.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(segments.get(segIdx).duration(), mover));
			updateNested(parentIdx, parentIsComposite, new MoverConfigs.CompositeMoverConfig(segments), change);
		}
	}

	private void buildTracingRows(String prefix, MoverConfigs.TracingConfig config, Supplier<MoverConfig> current,
								  Consumer<MoverConfig> change, Consumer<MoverConfig> refresh) {
		addNumberRow(prefix + "Speed", config.speed(), value -> updateTracing(current, change,
				c -> new MoverConfigs.TracingConfig(value, c.turnRate(), c.delay(), c.retarget(), c.offsetSpace(), c.offsetX(), c.offsetY(), c.offsetZ())),
				EvaluationTiming.SNAPSHOT);
		var defaultRate = NumberProvider.constant(TracingMover.DEFAULT_TURN_RATE);
		addBoolRow(prefix + tracingLabel("custom_steering"), config.customSteering(), enabled -> updateTracing(current, refresh,
				c -> new MoverConfigs.TracingConfig(c.speed(), enabled ? Optional.of(defaultRate) : Optional.empty(),
						Optional.empty(), c.retarget(), c.offsetSpace(), c.offsetX(), c.offsetY(), c.offsetZ())));
		if (config.customSteering()) {
			addNumberRow(prefix + tracingLabel("turn_rate"), config.turnRate().orElse(defaultRate), value -> updateTracing(current, change,
					c -> new MoverConfigs.TracingConfig(c.speed(), Optional.of(value), c.delay(), c.retarget(), c.offsetSpace(), c.offsetX(), c.offsetY(), c.offsetZ())),
					EvaluationTiming.SNAPSHOT);
			addNumberRow(prefix + tracingLabel("delay"), config.delay().orElse(NumberProvider.constant(0)), value -> updateTracing(current, change,
					c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), Optional.of(value), c.retarget(), c.offsetSpace(), c.offsetX(), c.offsetY(), c.offsetZ())),
					EvaluationTiming.SNAPSHOT);
		}
		addBoolRow(prefix + tracingLabel("retarget"), config.retarget(), value -> updateTracing(current, refresh,
				c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), c.delay(), value, c.offsetSpace(), c.offsetX(), c.offsetY(), c.offsetZ())));
		var spaces = TracingMover.OffsetSpace.values();
		String[] ids = java.util.Arrays.stream(spaces).map(space -> space.getSerializedName()).toArray(String[]::new);
		String[] labels = java.util.Arrays.stream(ids).map(id -> tracingLabel("space." + id)).toArray(String[]::new);
		addStringOptionRow(prefix + tracingLabel("offset_space"), ids, labels, config.offsetSpace().getSerializedName(),
				value -> updateTracing(current, refresh, c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), c.delay(), c.retarget(),
						spaces[java.util.Arrays.asList(ids).indexOf(value)], c.offsetX(), c.offsetY(), c.offsetZ())));
		addStringRow(prefix + tracingLabel("offset_x"), config.offsetX(), value -> updateTracing(current, change,
				c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), c.delay(), c.retarget(), c.offsetSpace(), value, c.offsetY(), c.offsetZ())),
				EvaluationTiming.MIXED);
		addStringRow(prefix + tracingLabel("offset_y"), config.offsetY(), value -> updateTracing(current, change,
				c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), c.delay(), c.retarget(), c.offsetSpace(), c.offsetX(), value, c.offsetZ())),
				EvaluationTiming.MIXED);
		addStringRow(prefix + tracingLabel("offset_z"), config.offsetZ(), value -> updateTracing(current, change,
				c -> new MoverConfigs.TracingConfig(c.speed(), c.turnRate(), c.delay(), c.retarget(), c.offsetSpace(), c.offsetX(), c.offsetY(), value)),
				EvaluationTiming.MIXED);
	}

	private static String tracingLabel(String key) {
		return Component.translatable("youkaishomecoming.spell_editor.action.tracing." + key).getString();
	}

	private static void updateTracing(Supplier<MoverConfig> current, Consumer<MoverConfig> change,
									  Function<MoverConfigs.TracingConfig, MoverConfigs.TracingConfig> update) {
		if (current.get() instanceof MoverConfigs.TracingConfig tracing) change.accept(update.apply(tracing));
	}

	private void updateCompositeSegment(int segIdx, MoverConfig newSubMover,
										Consumer<Optional<MoverConfig>> onParamChanged) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.CompositeMoverConfig c) {
			var segs = new java.util.ArrayList<>(c.segments());
			if (segIdx < segs.size()) {
				segs.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(segs.get(segIdx).duration(), newSubMover));
				onParamChanged.accept(Optional.of(new MoverConfigs.CompositeMoverConfig(segs)));
			}
		}
	}

	// --- Layered mover helpers ---

	/**
	 * Render inline parameter rows for a layer within a LayeredMover.
	 * Uses the same pattern as buildCompositeSegmentParams but reads from layered layers.
	 */
	private void buildLayeredLayerParams(MoverConfig layerCfg, int layerIdx,
										 Consumer<Optional<MoverConfig>> onTypeChanged,
										 Consumer<Optional<MoverConfig>> onParamChanged) {
		if (layerCfg instanceof MoverConfigs.AccelerationConfig acc) {
			buildAccelerationRows("  ", acc,
					() -> {
						MoverConfig current = getLayeredLayerMover(layerIdx);
						return current instanceof MoverConfigs.AccelerationConfig live ? live : acc;
					},
					updated -> updateLayeredLayer(layerIdx, updated.get(), onParamChanged),
					() -> onTypeChanged.accept(getCurrentMover()));
		} else if (layerCfg instanceof MoverConfigs.DecelerationConfig dc) {
			addNumberRow("  Factor", dc.factor(), v -> updateLayeredLayer(layerIdx,
					new MoverConfigs.DecelerationConfig(v), onParamChanged));
		} else if (layerCfg instanceof MoverConfigs.RotateConfig rot) {
			addNumberRow("  Deg/t", rot.degreesPerTick(), v -> updateLayeredLayer(layerIdx,
					new MoverConfigs.RotateConfig(v), onParamChanged));
		} else if (layerCfg instanceof MoverConfigs.PolarMoverConfig polar) {
			addNumberRow("  Radius", polar.radius(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							v, p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Rad Spd", polar.radialSpeed(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), v, p.radialAccel(), p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Rad Acc", polar.radialAccel(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), v, p.initialAngle(), p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Init Ang", polar.initialAngle(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), v, p.angularSpeed(), p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Ang Spd", polar.angularSpeed(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), v, p.angularAccel()), onParamChanged);
				}
			});
			addNumberRow("  Ang Acc", polar.angularAccel(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.PolarMoverConfig p) {
					updateLayeredLayer(layerIdx, new MoverConfigs.PolarMoverConfig(
							p.radius(), p.radialSpeed(), p.radialAccel(), p.initialAngle(), p.angularSpeed(), v), onParamChanged);
				}
			});
		} else if (layerCfg instanceof MoverConfigs.BezierMoverConfig bez) {
			buildNestedBezierParams(bez, layerIdx, false, onParamChanged);
		} else if (layerCfg instanceof MoverConfigs.FormulaMoverConfig fm) {
			buildNestedFormulaParams(fm, layerIdx, false, onParamChanged);
		} else if (layerCfg instanceof MoverConfigs.SplineMoverConfig sp) {
			buildNestedSplineParams(sp, layerIdx, false, onTypeChanged, onParamChanged);
		} else if (layerCfg instanceof MoverConfigs.CompositeMoverConfig || layerCfg instanceof MoverConfigs.LayeredMoverConfig) {
			// Recursive: render nested mover using the full mover editor at increased depth
			buildNestedMoverRows(Optional.of(layerCfg), layerIdx, false, onTypeChanged, onParamChanged);
		} else if (layerCfg instanceof MoverConfigs.OrbitalMoverConfig orb) {
			addNumberRow("  Ang Spd", orb.angularSpeed(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateLayeredLayer(layerIdx, new MoverConfigs.OrbitalMoverConfig(v, o.radius(), o.drift()), onParamChanged);
				}
			});
			addStringRow("  Radius", orb.radius(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateLayeredLayer(layerIdx, new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), v, o.drift()), onParamChanged);
				}
			});
			addStringRow("  Drift", orb.drift(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.OrbitalMoverConfig o) {
					updateLayeredLayer(layerIdx, new MoverConfigs.OrbitalMoverConfig(o.angularSpeed(), o.radius(), v), onParamChanged);
				}
			});
		} else if (layerCfg instanceof MoverConfigs.TranslateMoverConfig tr) {
			addStringCycleRow("  Space", TRANSLATE_SPACE_MODES, tr.space(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), t.aim(), v), onTypeChanged);
				}
			});
			addStringCycleRow("  Aim", TRANSLATE_AIM_MODES, tr.aim(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), t.speed(), v, t.space()), onTypeChanged);
				}
			});
			addNumberRow("  Speed", tr.speed(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), t.z(), v, t.aim(), t.space()), onParamChanged);
				}
			});
			String xLabel = "local".equalsIgnoreCase(tr.space()) ? "  X (fwd)" : "  X (east)";
			String yLabel = "local".equalsIgnoreCase(tr.space()) ? "  Y (right)" : "  Y (up)";
			String zLabel = "local".equalsIgnoreCase(tr.space()) ? "  Z (up)" : "  Z (south)";
			addStringRow(xLabel, tr.x(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(v, t.y(), t.z(), t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
			addStringRow(yLabel, tr.y(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(t.x(), v, t.z(), t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
			addStringRow(zLabel, tr.z(), v -> {
				MoverConfig current = getLayeredLayerMover(layerIdx);
				if (current instanceof MoverConfigs.TranslateMoverConfig t) {
					updateLayeredLayer(layerIdx, new MoverConfigs.TranslateMoverConfig(t.x(), t.y(), v, t.speed(), t.aim(), t.space()), onParamChanged);
				}
			}, EvaluationTiming.MIXED);
		}
		// ZeroMoverConfig has no params
	}

	/**
	 * Read the current layer mover from the live currentAction state.
	 */
	private MoverConfig getLayeredLayerMover(int layerIdx) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.LayeredMoverConfig lm) {
			if (layerIdx < lm.layers().size()) {
				return lm.layers().get(layerIdx);
			}
		}
		return null;
	}

	private void updateLayeredLayer(int layerIdx, MoverConfig newLayerMover,
									Consumer<Optional<MoverConfig>> onParamChanged) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.LayeredMoverConfig lm) {
			var layers = new java.util.ArrayList<>(lm.layers());
			if (layerIdx < layers.size()) {
				layers.set(layerIdx, newLayerMover);
				onParamChanged.accept(Optional.of(new MoverConfigs.LayeredMoverConfig(layers)));
			}
		}
	}

	/**
	 * Shared bezier parameter editor for nested contexts (composite segments or layered layers).
	 * @param isComposite true = update via composite segment, false = update via layered layer
	 */
	private void buildNestedBezierParams(MoverConfigs.BezierMoverConfig bez, int idx,
										 boolean isComposite, Consumer<Optional<MoverConfig>> onParamChanged) {
		addNumberRow("  CP1 Fwd", bez.cp1Forward(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(v, b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  CP1 Rt", bez.cp1Right(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), v, b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  CP1 Up", bez.cp1Up(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), v, b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  CP2 Fwd", bez.cp2Forward(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), v, b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  CP2 Rt", bez.cp2Right(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), v, b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  CP2 Up", bez.cp2Up(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), v, b.endForward(), b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  End Fwd", bez.endForward(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), v, b.endRight(), b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  End Rt", bez.endRight(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), v, b.endUp(), b.duration()), onParamChanged); });
		addNumberRow("  End Up", bez.endUp(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), v, b.duration()), onParamChanged); });
		addNumberRow("  Duration", bez.duration(), v -> { var b = getNestedBezier(idx, isComposite); if (b != null) updateNested(idx, isComposite, new MoverConfigs.BezierMoverConfig(b.cp1Forward(), b.cp1Right(), b.cp1Up(), b.cp2Forward(), b.cp2Right(), b.cp2Up(), b.endForward(), b.endRight(), b.endUp(), v), onParamChanged); });
	}

	private MoverConfigs.BezierMoverConfig getNestedBezier(int idx, boolean isComposite) {
		MoverConfig cfg = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
		return cfg instanceof MoverConfigs.BezierMoverConfig b ? b : null;
	}

	private void updateNested(int idx, boolean isComposite, MoverConfig newMover,
							  Consumer<Optional<MoverConfig>> onParamChanged) {
		if (isComposite) {
			updateCompositeSegment(idx, newMover, onParamChanged);
		} else {
			updateLayeredLayer(idx, newMover, onParamChanged);
		}
	}

	/** Nested formula mover params editor. */
	private void buildNestedFormulaParams(MoverConfigs.FormulaMoverConfig fm, int idx, boolean isComposite,
										  Consumer<Optional<MoverConfig>> onParamChanged) {
		addNumberRow("  Speed", fm.speed(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.FormulaMoverConfig f) {
				updateNested(idx, isComposite, new MoverConfigs.FormulaMoverConfig(f.x(), f.y(), f.z(), v), onParamChanged);
			}
		});
		addStringRow("  X (fwd)", fm.x(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.FormulaMoverConfig f) {
				updateNested(idx, isComposite, new MoverConfigs.FormulaMoverConfig(v, f.y(), f.z(), f.speed()), onParamChanged);
			}
		});
		addStringRow("  Y (right)", fm.y(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.FormulaMoverConfig f) {
				updateNested(idx, isComposite, new MoverConfigs.FormulaMoverConfig(f.x(), v, f.z(), f.speed()), onParamChanged);
			}
		});
		addStringRow("  Z (up)", fm.z(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.FormulaMoverConfig f) {
				updateNested(idx, isComposite, new MoverConfigs.FormulaMoverConfig(f.x(), f.y(), v, f.speed()), onParamChanged);
			}
		});
	}

	/** Nested spline mover params editor. */
	private void buildNestedSplineParams(MoverConfigs.SplineMoverConfig sp, int idx, boolean isComposite,
										 Consumer<Optional<MoverConfig>> onTypeChanged,
										 Consumer<Optional<MoverConfig>> onParamChanged) {
		addNumberRow("  Duration", sp.duration(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.SplineMoverConfig s) {
				updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(s.waypoints(), v, s.closed()), onParamChanged);
			}
		});
		addBoolRow("  Closed", sp.closed(), v -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.SplineMoverConfig s) {
				updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(s.waypoints(), s.duration(), v), onTypeChanged);
			}
		});
		for (int wi = 0; wi < sp.waypoints().size(); wi++) {
			var wp = sp.waypoints().get(wi);
			final int wpIdx = wi;
			addDoubleRow("  P" + (wi + 1) + " Fwd", wp[0], v -> {
				MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
				if (current instanceof MoverConfigs.SplineMoverConfig s) {
					var wps = new java.util.ArrayList<>(s.waypoints());
					if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{v, wps.get(wpIdx)[1], wps.get(wpIdx)[2]}); }
					updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed()), onParamChanged);
				}
			});
			addDoubleRow("  P" + (wi + 1) + " Rt", wp[1], v -> {
				MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
				if (current instanceof MoverConfigs.SplineMoverConfig s) {
					var wps = new java.util.ArrayList<>(s.waypoints());
					if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{wps.get(wpIdx)[0], v, wps.get(wpIdx)[2]}); }
					updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed()), onParamChanged);
				}
			});
			addDoubleRow("  P" + (wi + 1) + " Up", wp[2], v -> {
				MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
				if (current instanceof MoverConfigs.SplineMoverConfig s) {
					var wps = new java.util.ArrayList<>(s.waypoints());
					if (wpIdx < wps.size()) { wps.set(wpIdx, new double[]{wps.get(wpIdx)[0], wps.get(wpIdx)[1], v}); }
					updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed()), onParamChanged);
				}
			});
		}
		addFullWidthButton("[+] Add Waypoint", () -> {
			MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
			if (current instanceof MoverConfigs.SplineMoverConfig s) {
				var wps = new java.util.ArrayList<>(s.waypoints());
				wps.add(new double[]{5, 0, 0});
				updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed()), onTypeChanged);
			}
		});
		if (sp.waypoints().size() > 2) {
			addFullWidthButton("[-] Remove Last Waypoint", () -> {
				MoverConfig current = isComposite ? getCompositeSegmentMover(idx) : getLayeredLayerMover(idx);
				if (current instanceof MoverConfigs.SplineMoverConfig s) {
					var wps = new java.util.ArrayList<>(s.waypoints());
					if (wps.size() > 2) { wps.remove(wps.size() - 1); }
					updateNested(idx, isComposite, new MoverConfigs.SplineMoverConfig(wps, s.duration(), s.closed()), onTypeChanged);
				}
			});
		}
	}

	/**
	 * Recursively render a nested mover's internal parameters (for composite/layered inside composite/layered).
	 * Uses the parent's update callbacks to propagate changes up the tree.
	 */
	private void buildNestedMoverRows(Optional<MoverConfig> nestedMoverOpt, int parentIdx, boolean parentIsComposite,
									  Consumer<Optional<MoverConfig>> onTypeChanged,
									  Consumer<Optional<MoverConfig>> onParamChanged) {
		if (nestedMoverOpt.isEmpty()) return;
		MoverConfig nestedCfg = nestedMoverOpt.get();

		if (nestedCfg instanceof MoverConfigs.CompositeMoverConfig comp) {
			addStringRow("  Segments", String.valueOf(comp.segments().size()), v -> {});
			for (int si = 0; si < comp.segments().size(); si++) {
				var seg = comp.segments().get(si);
				final int segIdx = si;
				final int pIdx = parentIdx;
				String segLabel = "Nested Seg " + (si + 1) + " [" + getMoverType(Optional.of(seg.mover())) + "]";
				addSectionHeader(segLabel);
				if (!isSectionCollapsed(segLabel)) {
					currentDepth++;
					addNumberRow("  Duration", seg.duration(), v -> {
						MoverConfig parentMover = parentIsComposite ? getCompositeSegmentMover(pIdx) : getLayeredLayerMover(pIdx);
						if (parentMover instanceof MoverConfigs.CompositeMoverConfig c) {
							var segs = new java.util.ArrayList<>(c.segments());
							if (segIdx < segs.size()) {
								segs.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(v, segs.get(segIdx).mover()));
								updateNested(pIdx, parentIsComposite, new MoverConfigs.CompositeMoverConfig(segs), onParamChanged);
							}
						}
					});
					String subType = getMoverType(Optional.of(seg.mover()));
					addStringCycleRow("  Type", COMPOSITE_MOVER_TYPES, subType, newSubType -> {
						MoverConfig parentMover = parentIsComposite ? getCompositeSegmentMover(pIdx) : getLayeredLayerMover(pIdx);
						if (parentMover instanceof MoverConfigs.CompositeMoverConfig c) {
							var segs = new java.util.ArrayList<>(c.segments());
							if (segIdx < segs.size()) {
								var newMover = createDefaultMover(newSubType);
								if (newMover.isPresent()) {
									segs.set(segIdx, new MoverConfigs.CompositeMoverConfig.Segment(segs.get(segIdx).duration(), newMover.get()));
									updateNested(pIdx, parentIsComposite, new MoverConfigs.CompositeMoverConfig(segs), onTypeChanged);
								}
							}
						}
					});
					// Render sub-mover params (non-recursive for now to prevent infinite depth)
					if (currentDepth < 4 && seg.mover() instanceof MoverConfigs.TracingConfig tracing) {
						Supplier<MoverConfig> current = () -> {
							MoverConfig parent = parentIsComposite ? getCompositeSegmentMover(pIdx) : getLayeredLayerMover(pIdx);
							return parent instanceof MoverConfigs.CompositeMoverConfig c && segIdx < c.segments().size()
									? c.segments().get(segIdx).mover() : null;
						};
						buildTracingRows("  ", tracing, current,
								updated -> updateNestedCompositeSegment(pIdx, parentIsComposite, segIdx, updated, onParamChanged),
								updated -> updateNestedCompositeSegment(pIdx, parentIsComposite, segIdx, updated, onTypeChanged));
					} else if (currentDepth < 4) {
						buildCompositeSegmentParams(seg.mover(), parentIdx, onTypeChanged, onParamChanged);
					}
					currentDepth--;
				}
			}
		} else if (nestedCfg instanceof MoverConfigs.LayeredMoverConfig layered) {
			addStringRow("  Layers", String.valueOf(layered.layers().size()), v -> {});
			for (int li = 0; li < layered.layers().size(); li++) {
				var layerCfg = layered.layers().get(li);
				final int layerIdx = li;
				final int pIdx = parentIdx;
				String layerLabel = "Nested L" + (li + 1) + " [" + getMoverType(Optional.of(layerCfg)) + "]";
				addSectionHeader(layerLabel);
				if (!isSectionCollapsed(layerLabel)) {
					currentDepth++;
					String subType = getMoverType(Optional.of(layerCfg));
					addStringCycleRow("  Type", SUB_MOVER_TYPES, subType, newSubType -> {
						MoverConfig parentMover = parentIsComposite ? getCompositeSegmentMover(pIdx) : getLayeredLayerMover(pIdx);
						if (parentMover instanceof MoverConfigs.LayeredMoverConfig lm) {
							var layers = new java.util.ArrayList<>(lm.layers());
							if (layerIdx < layers.size()) {
								var newMover = createDefaultMover(newSubType);
								if (newMover.isPresent()) {
									layers.set(layerIdx, newMover.get());
									updateNested(pIdx, parentIsComposite, new MoverConfigs.LayeredMoverConfig(layers), onTypeChanged);
								}
							}
						}
					});
					// Render sub-layer params (non-recursive for now to prevent infinite depth)
					if (currentDepth < 4) {
						buildLayeredLayerParams(layerCfg, parentIdx, onTypeChanged, onParamChanged);
					}
					currentDepth--;
				}
			}
		}
	}

	// --- Multi-bezier helpers ---

	private MoverConfigs.MultiBezierMoverConfig.BezierSegment getMultiBezierSegment(int segIdx) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.MultiBezierMoverConfig m) {
			if (segIdx < m.segments().size()) {
				return m.segments().get(segIdx);
			}
		}
		return null;
	}

	private void updateMultiBezierSegment(int segIdx, MoverConfigs.MultiBezierMoverConfig.BezierSegment newSeg,
										  Consumer<Optional<MoverConfig>> onParamChanged) {
		var cur = getCurrentMover();
		if (cur.isPresent() && cur.get() instanceof MoverConfigs.MultiBezierMoverConfig m) {
			var segs = new java.util.ArrayList<>(m.segments());
			if (segIdx < segs.size()) {
				segs.set(segIdx, newSeg);
				onParamChanged.accept(Optional.of(new MoverConfigs.MultiBezierMoverConfig(segs)));
			}
		}
	}

	// --- Notification helpers ---

	private void notifyDanmaku(Function<FireDanmakuAction, SpellAction> modifier) {
		notifyDanmaku(modifier, false);
	}

	private void notifyDanmaku(Function<FireDanmakuAction, SpellAction> modifier, boolean rebuild) {
		notifyAction(FireDanmakuAction.class, modifier, rebuild);
	}

	private void notifyLaser(Function<FireLaserAction, SpellAction> modifier) {
		notifyLaser(modifier, false);
	}

	private void notifyLaser(Function<FireLaserAction, SpellAction> modifier, boolean rebuild) {
		notifyAction(FireLaserAction.class, modifier, rebuild);
	}

	private void notifyTextDanmaku(Function<FireTextDanmakuAction, SpellAction> modifier) {
		notifyTextDanmaku(modifier, false);
	}

	private void notifyTextDanmaku(Function<FireTextDanmakuAction, SpellAction> modifier, boolean rebuild) {
		notifyAction(FireTextDanmakuAction.class, modifier, rebuild);
	}

	private void notifyConditional(Function<SpellActions.ConditionalAction, SpellAction> modifier) {
		notifyConditional(modifier, false);
	}

	private void notifyConditional(Function<SpellActions.ConditionalAction, SpellAction> modifier, boolean rebuild) {
		notifyAction(SpellActions.ConditionalAction.class, modifier, rebuild);
	}

	private <A extends SpellAction> void notifyAction(Class<A> type, Function<A, SpellAction> modifier, boolean rebuild) {
		notifySimple(old -> type.isInstance(old) ? modifier.apply(type.cast(old)) : old, rebuild);
	}

	private void notifySimple(Function<SpellAction, SpellAction> modifier) {
		notifySimple(modifier, false);
	}

	private void notifySimple(Function<SpellAction, SpellAction> modifier, boolean rebuild) {
		if (currentAction == null) return;
		SpellAction newAction;
		if (currentAction instanceof SpellActions.DisabledAction da) {
			// Unwrap, modify inner, re-wrap
			var modified = modifier.apply(da.inner());
			newAction = new SpellActions.DisabledAction(modified);
		} else {
			newAction = modifier.apply(currentAction);
		}
		if (!java.util.Objects.equals(currentAction, newAction)) {
			currentAction = newAction;
			onActionChanged.accept(newAction);
		}
		// Value edits retain their text widgets; discrete controls request their own refresh.
		if (rebuild) refreshCurrentView();
	}

	// --- Row builders ---

	private <E extends Enum<E>> void addEnumRow(String label, E[] values, E current, Consumer<E> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		String[] displayNames = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			displayNames[i] = SpellEditorLocalization.t(formatEnum(values[i]));
		}
		int selectedIndex = current.ordinal();
		int rowIndex = rows.size();
		var btn = Button.builder(Component.literal(displayNames[selectedIndex] + " \u25BC"), b -> {
			openDropdown(java.util.Arrays.stream(values).map(Enum::name).toArray(String[]::new), displayNames, selectedIndex, idx -> onChange.accept(values[idx]), rowIndex);
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, btn, false));
	}

	private <E extends Enum<E>> void addEnumSubsetRow(String label, E[] values, E current, Consumer<E> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		String[] displayNames = new String[values.length];
		int selectedIndex = -1;
		for (int i = 0; i < values.length; i++) {
			displayNames[i] = SpellEditorLocalization.t(formatEnum(values[i]));
			if (values[i] == current) selectedIndex = i;
		}
		int dropdownSelectedIndex = selectedIndex;
		String currentName = selectedIndex >= 0
				? displayNames[selectedIndex] : SpellEditorLocalization.t(formatEnum(current));
		int rowIndex = rows.size();
		var btn = Button.builder(Component.literal(currentName + " \u25BC"), b -> {
			openDropdown(java.util.Arrays.stream(values).map(Enum::name).toArray(String[]::new), displayNames, dropdownSelectedIndex, idx -> onChange.accept(values[idx]), rowIndex);
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, btn, false));
	}

	private void addBulletRow(YHDanmaku.Bullet current, Consumer<YHDanmaku.Bullet> onChange) {
		YHDanmaku.Bullet[] values = YHDanmaku.Bullet.values();
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		String[] displayNames = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			String name = SpellEditorLocalization.danmakuBulletShapeName(values[i].name);
			displayNames[i] = values[i].category == YHDanmaku.BulletCategory.GIANT ? "giant/" + name : name;
		}
		int selectedIndex = current.ordinal();
		int rowIndex = rows.size();
		var btn = Button.builder(Component.literal(displayNames[selectedIndex] + " \u25BC"), b -> {
			openDropdown(java.util.Arrays.stream(values).map(Enum::name).toArray(String[]::new), displayNames, selectedIndex, idx -> onChange.accept(values[idx]), rowIndex);
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow("Bullet", btn, false));
	}

	private void addStringCycleRow(String label, String[] values, String current, Consumer<String> onChange) {
		addStringOptionRow(label, values, values, current, onChange);
	}

	private void addStringOptionRow(String label, String[] values, String[] displayNames, String current, Consumer<String> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		String[] localizedDisplayNames = new String[displayNames.length];
		for (int i = 0; i < displayNames.length; i++) {
			localizedDisplayNames[i] = SpellEditorLocalization.t(displayNames[i]);
		}
		int selectedIdx = -1;
		for (int i = 0; i < values.length; i++) {
			if (values[i].equals(current)) {
				selectedIdx = i;
				break;
			}
		}
		final int selectedIndex = selectedIdx;
		String display = selectedIndex >= 0 && selectedIndex < localizedDisplayNames.length ? localizedDisplayNames[selectedIndex] : SpellEditorLocalization.t(current);
		int rowIndex = rows.size();
		var btn = Button.builder(Component.literal(display + " \u25BC"), b -> {
			openDropdown(values, localizedDisplayNames, selectedIndex, idx -> onChange.accept(values[idx]), rowIndex);
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, btn, false));
	}

	/** A string option whose values are read when the dropdown is opened. */
	private void addDynamicStringOptionRow(String label, String current,
			Supplier<List<String>> valuesSupplier, Consumer<String> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		int rowIndex = rows.size();
		String shown = current == null ? "" : current;
		var btn = Button.builder(Component.literal(shown + " \u25BC"), ignored -> {
			List<String> values = new ArrayList<>();
			if (valuesSupplier != null) {
				List<String> supplied = valuesSupplier.get();
				if (supplied != null) values.addAll(supplied);
			}
			values.removeIf(value -> value == null || value.isBlank());
			if (!shown.isBlank() && !values.contains(shown)) values.add(shown);
			List<String> choices = values.stream().distinct().sorted().toList();
			if (choices.isEmpty()) return;
			String[] options = choices.toArray(String[]::new);
			int selected = choices.indexOf(shown);
			openDropdown(options, options, selected, idx -> onChange.accept(choices.get(idx)), rowIndex);
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, btn, false));
	}

	// Expression autocomplete keywords
	private static final String[] EXPR_FUNCTIONS = {
			"rand", "random", "lerp", "lerp_time", "hp", "health", "by_health",
			"tick_mod", "sin_deg", "cos_deg", "sin_rad", "cos_rad", "sqrt", "abs", "floor", "ceil", "round", "float32",
			"pow", "root", "log", "ln", "exp", "max", "min", "clamp", "gaussian", "choose", "if_lt", "if_le", "if_gt", "if_ge", "if_eq", "if_ne",
			"tick", "phase_tick", "total_tick", "distance",
			"target_height", "target_fly_time", "target_speed", "game_difficulty",
			"caster_x", "caster_y", "caster_z", "caster_max_health", "caster_power",
			"target_x", "target_y", "target_z", "target_facing_x", "target_facing_y", "target_facing_z",
			"caster_facing_x", "caster_facing_y", "caster_facing_z",
			"source_position_x", "source_position_y", "source_position_z",
			"source_velocity_x", "source_velocity_y", "source_velocity_z", "vx", "vy", "vz",
			"source_direction_x", "source_direction_y", "source_direction_z", "source_speed",
			"source_size", "source_spread", "source_lifetime", "source_age", "source_remaining_lifetime",
			"source_hook_x", "source_hook_y", "source_hook_z",
			"source_end_x", "source_end_y", "source_end_z",
			"source_clipped_end_x", "source_clipped_end_y", "source_clipped_end_z",
			"hit_x", "hit_y", "hit_z", "start_x", "start_y", "start_z",
			"hit_normal_x", "hit_normal_y", "hit_normal_z"
	};

	/** Returns the insert template for a function (with parens and commas). */
	private static String getFuncInsertText(String name) {
		if (name.equals("rand") || name.equals("random")) return "rand(, )";
		if (name.equals("lerp") || name.equals("lerp_time")) return "lerp(, , )";
		if (name.equals("hp") || name.equals("health") || name.equals("by_health")) return "hp(, )";
		if (name.equals("tick_mod")) return "tick_mod()";
		if (name.equals("sin_deg")) return "sin_deg()";
		if (name.equals("cos_deg")) return "cos_deg()";
		if (name.equals("sin_rad")) return "sin_rad()";
		if (name.equals("cos_rad")) return "cos_rad()";
		if (name.equals("sqrt")) return "sqrt()";
		if (name.equals("abs")) return "abs()";
		if (name.equals("floor")) return "floor()";
		if (name.equals("ceil")) return "ceil()";
		if (name.equals("float32")) return "float32()";
		if (name.equals("round")) return "round()";
		if (name.equals("pow")) return "pow(, )";
		if (name.equals("root")) return "root(, )";
		if (name.equals("log") || name.equals("ln")) return "log()";
		if (name.equals("exp")) return "exp()";
		if (name.equals("max")) return "max(, )";
		if (name.equals("min")) return "min(, )";
		if (name.equals("clamp")) return "clamp(, , )";
		if (name.startsWith("if_")) return name + "($, , , )";
		if (name.equals("gaussian")) return "gaussian(, )";
		if (name.equals("choose")) return "choose(, )";
		return name; // bare keyword (tick, phase_tick, total_tick, distance, caster_x, etc.)
	}

	/** Returns the cursor position within the template string (right after first '('). */
	private static int getFuncCursorInTemplate(String name) {
		if (name.equals("rand") || name.equals("random")) return 5;
		if (name.equals("lerp") || name.equals("lerp_time")) return 5;
		if (name.equals("hp") || name.equals("health") || name.equals("by_health")) return 3;
		if (name.equals("tick_mod")) return 9;
		if (name.equals("sin_deg")) return 8;
		if (name.equals("cos_deg")) return 8;
		if (name.equals("sin_rad")) return 8;
		if (name.equals("cos_rad")) return 8;
		if (name.equals("sqrt")) return 5;
		if (name.equals("abs")) return 4;
		if (name.equals("floor")) return 6;
		if (name.equals("ceil")) return 5;
		if (name.equals("float32")) return 8;
		if (name.equals("round")) return 6;
		if (name.equals("pow")) return 4;
		if (name.equals("root")) return 5;
		if (name.equals("log") || name.equals("ln")) return name.length() + 1;
		if (name.equals("exp")) return 4;
		if (name.startsWith("if_")) return name.length() + 2;
		return name.length(); // bare keyword
	}

	/** Returns the display name with signature for the completion list. */
	private static String getFuncDisplayName(String name) {
		if (name.equals("rand") || name.equals("random")) return "rand(min, max)";
		if (name.equals("lerp") || name.equals("lerp_time")) return "lerp(start, end, dur)";
		if (name.equals("hp") || name.equals("health") || name.equals("by_health")) return "hp(full, empty)";
		if (name.equals("tick_mod")) return "tick_mod(period)";
		if (name.equals("sin_deg")) return "sin_deg(deg, amp?, phaseDeg?)";
		if (name.equals("cos_deg")) return "cos_deg(deg, amp?, phaseDeg?)";
		if (name.equals("sin_rad")) return "sin_rad(rad, amp?, phaseRad?)";
		if (name.equals("cos_rad")) return "cos_rad(rad, amp?, phaseRad?)";
		if (name.equals("sqrt")) return "sqrt(input)";
		if (name.equals("abs")) return "abs(input)";
		if (name.equals("floor")) return "floor(input)";
		if (name.equals("ceil")) return "ceil(input)";
		if (name.equals("float32")) return "float32(input)";
		if (name.equals("round")) return "round(input)";
		if (name.equals("pow")) return "pow(base, exp)";
		if (name.equals("root")) return "root(value, degree)";
		if (name.equals("log") || name.equals("ln")) return "log(input, base?)";
		if (name.equals("exp")) return "exp(input)";
		return name;
	}

	// Rainbow bracket colors (cycle through these for nesting depth)
	private static final int[] BRACKET_COLORS = {
			0xFFDD44, // depth 0: yellow (also used for function parens)
			0xFF6666, // depth 1: red
			0x66FF66, // depth 2: green
			0x6688FF, // depth 3: blue
			0xFF66FF, // depth 4: magenta
			0xFFAA44, // depth 5: orange
	};
	private static final int COLOR_VARIABLE = 0x55FFFF;  // aqua
	private static final int COLOR_FUNCTION = 0xFFDD44;  // yellow
	private static final int COLOR_KEYWORD = 0xFFDD44;   // yellow (tick, distance, etc.)
	private static final java.util.Set<String> KNOWN_FUNCTIONS = java.util.Set.of(
			"rand", "random", "lerp", "lerp_time", "hp", "health", "by_health",
			"tick_mod", "sin_deg", "cos_deg", "sin_rad", "cos_rad", "sqrt", "abs", "floor", "ceil", "round", "float32",
			"pow", "root", "log", "ln", "exp", "max", "min", "clamp", "gaussian", "choose", "if_lt", "if_le", "if_gt", "if_ge", "if_eq", "if_ne"
	);
	private static final java.util.Set<String> KNOWN_KEYWORDS = java.util.Arrays.stream(EXPR_FUNCTIONS)
			.filter(name -> !KNOWN_FUNCTIONS.contains(name))
			.collect(java.util.stream.Collectors.toUnmodifiableSet());

	/**
	 * Compute per-character color array for expression syntax highlighting.
	 * Returns 0 for default color, or an RGB int for colored characters.
	 */
	private static int[] computeExprColors(String text, boolean valid) {
		int[] colors = new int[text.length()];
		if (text.isEmpty()) return colors;
		// Variables: $name → aqua
		for (int i = 0; i < text.length(); i++) {
			if (text.charAt(i) == '$') {
				colors[i] = COLOR_VARIABLE;
				int j = i + 1;
				while (j < text.length() && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '_')) {
					colors[j] = COLOR_VARIABLE;
					j++;
				}
				i = j - 1;
			}
		}
		// Functions and keywords: name followed by ( → yellow
		for (int i = 0; i < text.length(); i++) {
			if (Character.isLetter(text.charAt(i)) || text.charAt(i) == '_') {
				int j = i;
				while (j < text.length() && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '_')) j++;
				String word = text.substring(i, j);
				// Check if followed by ( → function
				int afterWord = j;
				while (afterWord < text.length() && text.charAt(afterWord) == ' ') afterWord++;
				if (afterWord < text.length() && text.charAt(afterWord) == '(' && KNOWN_FUNCTIONS.contains(word)) {
					for (int k = i; k < j; k++) colors[k] = COLOR_FUNCTION;
				} else if (KNOWN_KEYWORDS.contains(word)) {
					for (int k = i; k < j; k++) colors[k] = COLOR_KEYWORD;
				}
				i = j - 1;
			}
		}
		// Rainbow brackets (only if expression is valid)
		if (valid) {
			int depth = 0;
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c == '(') {
					// If this ( is preceded by a function name, keep function color (yellow)
					if (colors[i] == 0) {
						colors[i] = BRACKET_COLORS[depth % BRACKET_COLORS.length];
					}
					depth++;
				} else if (c == ')') {
					depth = Math.max(0, depth - 1);
					if (colors[i] == 0) {
						colors[i] = BRACKET_COLORS[depth % BRACKET_COLORS.length];
					}
				}
			}
		}
		return colors;
	}

	private final List<EditBox> exprEditBoxes = new ArrayList<>();
	private final Map<EditBox, java.util.function.Supplier<List<String>>> stringCompletionSuppliers = new HashMap<>();
	private final Set<EditBox> listCompletionTargets = new HashSet<>();
	private final Set<EditBox> folderCompletionTargets = new HashSet<>();
	private final Set<EditBox> catalogTargets = new HashSet<>();
	private final Set<EditBox> modelCatalogTargets = new HashSet<>();
	private EditorCatalogPicker catalogPicker;
	private AbstractWidget catalogTarget;
	private final Map<EditBox, Function<String, String>> completionFolderFunctions = new HashMap<>();
	private final Map<EditBox, Function<String, String>> completionLabelFunctions = new HashMap<>();
	private EditBox commandEditBox;
	private EditBox soundEditBox;
	private CommandSuggestions commandSuggestions;

	// Expression completion overlay
	private record ExprCompletionItem(@Nullable String value, String label, boolean folder,
			String groupKey, int depth) {
	}

	private static final Set<String> EXPANDED_EXPR_COMPLETION_GROUPS = new HashSet<>();
	private List<ExprCompletionItem> exprCompletionItems = null;
	private List<String> exprCompletionMatches = List.of();
	private boolean exprCompletionGrouped = false;
	private int exprCompletionHoverIndex = -1;
	private EditBox exprCompletionTarget = null;
	private int exprCompletionInsertStart = -1;
	private int exprCompletionScrollOffset = 0;

	// Plain string field completion overlay
	private record StringCompletionItem(String value, String label, boolean folder, String folderKey, int depth) {
	}

	private final Map<EditBox, Set<String>> expandedCompletionFolders = new HashMap<>();
	private final Map<EditBox, Set<String>> manualCompletionFolders = new HashMap<>();
	private List<StringCompletionItem> stringCompletionItems = null;
	private int stringCompletionHoverIndex = -1;
	private EditBox stringCompletionTarget = null;
	private int stringCompletionInsertStart = -1;
	private int stringCompletionInsertEnd = -1;
	private int stringCompletionScrollOffset = 0;
	private boolean stringCompletionFilterByPrefix;
	private boolean stringCompletionKeyboardNavigation;
	private int stringCompletionMouseX, stringCompletionMouseY;

	private int[] computeCompletionBounds(EditBox target, int itemCount) {
		int cx = Math.max(x, Math.min(x + w - 20, target.getX()));
		int cw = Math.max(20, Math.min(Math.max(target.getWidth(), 120), x + w - cx));
		int desired = Math.min(itemCount, DROPDOWN_MAX_VISIBLE);
		int below = Math.max(0, y + h - (target.getY() + target.getHeight()));
		int above = Math.max(0, target.getY() - y);
		boolean openBelow = below >= desired * DROPDOWN_ITEM_H || below >= above;
		int available = openBelow ? below : above;
		int visible = Math.max(1, Math.min(desired, available / DROPDOWN_ITEM_H));
		int height = visible * DROPDOWN_ITEM_H;
		int cy = openBelow ? target.getY() + target.getHeight() : target.getY() - height;
		cy = Math.max(y, Math.min(y + h - height, cy));
		return new int[]{cx, cy, cw, height, visible};
	}

	private void addNumberRow(String label, NumberProvider provider, Consumer<NumberProvider> onChange) {
		addNumberRow(label, provider, onChange, false, null);
	}

	private void addNumberRow(String label, NumberProvider provider, Consumer<NumberProvider> onChange, @Nullable EvaluationTiming timing) {
		addNumberRow(label, provider, onChange, false, timing);
	}

	private void addNumberRow(String label, NumberProvider provider, Consumer<NumberProvider> onChange, boolean overridden) {
		addNumberRow(label, provider, onChange, overridden, null);
	}

	private void addNumberRow(String label, NumberProvider provider, Consumer<NumberProvider> onChange, boolean overridden, @Nullable EvaluationTiming timing) {
		double value = provider instanceof NumberProviders.Constant c ? c.value() : 0;
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setMaxLength(256);
		String unparsed = NumberExprParser.unparse(provider);
		editBox.setValue(unparsed != null ? unparsed : formatNumber(value));
		editBox.setResponder(text -> {
			NumberProvider parsed = NumberExprParser.parse(text);
			if (parsed != null) {
				onChange.accept(parsed);
			}
		});
		// 离开焦点时主动触发解析同步，防止切换运算符时丢失编辑框最新值
		editBox.setFocused(false);
		// Syntax-aware formatter: variables=aqua, functions=yellow, rainbow brackets
		editBox.setFormatter((text, displayPos) -> {
			String fullValue = editBox.getValue();
			boolean valid = !fullValue.trim().isEmpty() && NumberExprParser.parse(fullValue.trim()) != null;
			// Pre-compute per-character color for the full text
			int[] colors = computeExprColors(fullValue, valid);
			// Build FormattedCharSequence for the visible slice
			var defaultStyle = net.minecraft.network.chat.Style.EMPTY;
			var parts = new java.util.ArrayList<FormattedCharSequence>();
			int end = Math.min(displayPos + text.length(), fullValue.length());
			int runStart = displayPos;
			for (int ci = displayPos; ci <= end; ci++) {
				if (ci == end || (ci > runStart && colors[ci] != colors[ci - 1])) {
					int localStart = runStart - displayPos;
					int localEnd = ci - displayPos;
					if (localEnd > localStart && localEnd <= text.length()) {
						int c = colors[runStart];
						var style = c != 0 ? defaultStyle.withColor(net.minecraft.network.chat.TextColor.fromRgb(c)) : defaultStyle;
						parts.add(FormattedCharSequence.forward(text.substring(localStart, localEnd), style));
					}
					runStart = ci;
				}
			}
			if (parts.isEmpty()) {
				parts.add(FormattedCharSequence.forward(text, defaultStyle));
			}
			return FormattedCharSequence.composite(parts);
		});
		String displayLabel = label;
		if (!(provider instanceof NumberProviders.Constant)) {
			displayLabel = label + "*";
		}
		exprEditBoxes.add(editBox);
		rows.add(new EditorRow(displayLabel, editBox, false, -1, currentDepth, false, overridden, timing));
	}

	private void addBoolRow(String label, boolean value, Consumer<Boolean> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var btn = Button.builder(Component.literal(SpellEditorLocalization.t(value ? "ON" : "OFF")), b -> {
			viewRefresh.interact(() -> onChange.accept(!value));
		}).bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, btn, false));
	}

	private void addIntRow(String label, int value, Consumer<Integer> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setValue(String.valueOf(value));
		editBox.setResponder(text -> {
			try {
				onChange.accept(Integer.parseInt(text));
			} catch (NumberFormatException ignored) {
			}
		});
		rows.add(new EditorRow(label, editBox, false));
	}

	private void addColorRow(String label, int value, Consumer<Integer> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setMaxLength(16);
		editBox.setValue(String.format("0x%08X", value));
		editBox.setResponder(text -> {
			Integer parsed = parseColor(text);
			if (parsed != null) {
				onChange.accept(parsed);
			}
		});
		rows.add(new EditorRow(label, editBox, false));
	}

	private void addFloatRow(String label, float value, Consumer<Float> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setValue(String.format("%.2f", value));
		editBox.setResponder(text -> {
			try {
				onChange.accept(Float.parseFloat(text));
			} catch (NumberFormatException ignored) {
			}
		});
		rows.add(new EditorRow(label, editBox, false));
	}

	private void addDoubleRow(String label, double value, Consumer<Double> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setValue(formatNumber(value));
		editBox.setResponder(text -> {
			try {
				onChange.accept(Double.parseDouble(text));
			} catch (NumberFormatException ignored) {
			}
		});
		rows.add(new EditorRow(label, editBox, false));
	}

	private void addStringRow(String label, String value, Consumer<String> onChange) {
		addStringRow(label, value, onChange, null);
	}

	private void addStringRow(String label, String value, Consumer<String> onChange, @Nullable EvaluationTiming timing) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setMaxLength(256);
		editBox.setValue(value == null ? "" : value);
		editBox.setResponder(onChange);
		if (timing != null) {
			// 公式输入框附加语法高亮与变量补全
			editBox.setFormatter((text, displayPos) -> {
				String fullValue = editBox.getValue();
				boolean valid = !fullValue.trim().isEmpty()
						&& (FormulaExpr.parse(sanitizeFormulaForValidation(fullValue.trim())) != null
						|| FormulaExpr.parseRich(sanitizeFormulaForValidation(fullValue.trim())) != null);
				int[] colors = computeExprColors(fullValue, valid);
				var defaultStyle = net.minecraft.network.chat.Style.EMPTY;
				var parts = new java.util.ArrayList<FormattedCharSequence>();
				int end = Math.min(displayPos + text.length(), fullValue.length());
				int runStart = displayPos;
				for (int ci = displayPos; ci <= end; ci++) {
					if (ci == end || (ci > runStart && colors[ci] != colors[ci - 1])) {
						int localStart = runStart - displayPos;
						int localEnd = ci - displayPos;
						if (localEnd > localStart && localEnd <= text.length()) {
							int c = colors[runStart];
							var style = c != 0 ? defaultStyle.withColor(net.minecraft.network.chat.TextColor.fromRgb(c)) : defaultStyle;
							parts.add(FormattedCharSequence.forward(text.substring(localStart, localEnd), style));
						}
						runStart = ci;
					}
				}
				if (parts.isEmpty()) {
					parts.add(FormattedCharSequence.forward(text, defaultStyle));
				}
				return FormattedCharSequence.composite(parts);
			});
			exprEditBoxes.add(editBox);
		}
		rows.add(new EditorRow(label, editBox, false, -1, currentDepth, false, false, timing));
	}

	private EditBox addSuggestStringRow(String label, String value, java.util.function.Supplier<List<String>> suggestions, Consumer<String> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setMaxLength("Command".equals(label) ? 32500 : 256);
		editBox.setValue(value);
		if ("Command".equals(label)) {
			commandEditBox = editBox;
			editBox.setResponder(text -> {
				onChange.accept(text);
				if (commandSuggestions != null) commandSuggestions.updateCommandInfo();
			});
		} else {
			if ("Sound".equals(label)) soundEditBox = editBox;
			editBox.setResponder(text -> {
				onChange.accept(text);
				// Keep an open catalog synchronized with the query as the user types.
				if (stringCompletionTarget == editBox && !openStringOptions(editBox, true)) {
					closeStringCompletion();
				}
			});
		}
		if (!"Command".equals(label)) stringCompletionSuppliers.put(editBox, suggestions);
		rows.add(new EditorRow(label, editBox, false));
		return editBox;
	}

	private void addButtonRow(String label, Runnable action) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var button = Button.builder(Component.literal(SpellEditorLocalization.t(label)), ignored -> viewRefresh.interact(action))
				.bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow(label, button, false));
	}

	private void addListSuggestStringRow(String label, String value, java.util.function.Supplier<List<String>> suggestions, Consumer<String> onChange) {
		int widgetW = w - LABEL_WIDTH - PADDING * 3;
		var editBox = newEditorEditBox(label, widgetW);
		editBox.setMaxLength(256);
		editBox.setValue(value);
		editBox.setResponder(onChange::accept);
		stringCompletionSuppliers.put(editBox, suggestions);
		listCompletionTargets.add(editBox);
		rows.add(new EditorRow(label, editBox, false));
	}

	private EditBox newEditorEditBox(String label, int widgetW) {
		return EditorTextBoxes.create(Minecraft.getInstance().font, 0, 0,
				widgetW, ROW_HEIGHT - 4, Component.literal(label));
	}

	private static String sanitizeFormulaForValidation(String text) {
		if (text == null) return "";
		// $var, phase_tick, total_tick 等在创建 mover 前会被 bindFormula 替换为数值常数
		String sanitized = text.replaceAll("\\$[a-zA-Z0-9_]+", "1.0");
		sanitized = sanitized.replaceAll("\\bphase_tick\\b", "1.0");
		sanitized = sanitized.replaceAll("\\btotal_tick\\b", "1.0");
		return sanitized;
	}

	private Integer parseColor(String text) {
		String value = text.trim();
		if (value.isEmpty()) return null;
		try {
			if (value.startsWith("#")) {
				long raw = Long.parseLong(value.substring(1), 16);
				if (value.length() == 7) {
					raw |= 0xFF000000L;
				}
				return (int) raw;
			}
			return (int) (long) Long.decode(value);
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private void addFullWidthButton(String text, Runnable onClick) {
		int widgetW = w - PADDING * 2;
		var btn = Button.builder(Component.literal(SpellEditorLocalization.t(text)), b -> viewRefresh.interact(onClick))
				.bounds(0, 0, widgetW, ROW_HEIGHT - 2).build();
		rows.add(new EditorRow("", btn, true));
	}

	/**
	 * Add a collapsible section header. When clicked, toggles visibility of subsequent rows
	 * at deeper depth levels until the next section at the same or lower depth.
	 * The button text color indicates nesting depth.
	 */
	private void addSectionHeader(String label) {
		boolean collapsed = collapsedSections.contains(label);
		String prefix = collapsed ? "\u25B6 " : "\u25BC ";
		int depthColor = getSectionHeaderColor(currentDepth);
		// Use an invisible placeholder widget instead of Button for compact 14px section headers
		var placeholder = createInvisiblePlaceholder(w - PADDING * 2, SECTION_HEADER_HEIGHT - 2);
		rows.add(new EditorRow(prefix + label, placeholder, true, -1, currentDepth, true, false));
	}

	/** Color for section header text based on depth. */
	/**
	 * 命中分区表头则折叠/展开该分区。属性面板与类型选择器共用同一实现。
	 *
	 * @return true 表示本次点击已被消费
	 */
	private boolean toggleSectionHeaderAt(double mouseX, double mouseY) {
		if (!isMouseOver(mouseX, mouseY)) {
			return false;
		}
		for (int i = 0; i < rows.size(); i++) {
			EditorRow row = rows.get(i);
			if (!row.sectionHeader()) continue;
			int rowY = y + getRowY(i) - scrollOffset;
			int rowH = getRowHeight(i);
			if (mouseY >= rowY && mouseY < rowY + rowH
					&& mouseX >= x + PADDING && mouseX < x + w - PADDING) {
				// Strip the collapse indicator prefix (▶ or ▼ + space) to get the section key
				String fullLabel = row.label();
				String sectionLabel = fullLabel.length() > 2 ? fullLabel.substring(2) : fullLabel;
				viewRefresh.interact(() -> {
					if (!collapsedSections.remove(sectionLabel)) collapsedSections.add(sectionLabel);
				});
				return true;
			}
		}
		return false;
	}

	private static int getSectionHeaderColor(int depth) {
		return switch (depth) {
			case 0 -> 0xFFFFCC44; // gold (top level)
			case 1 -> 0xFF66BBFF; // blue
			case 2 -> 0xFF66FF88; // green
			case 3 -> 0xFFFFAA44; // orange
			case 4 -> 0xFFCC77FF; // purple
			default -> 0xFFBBBBBB; // gray
		};
	}

	/** Check if a section is currently collapsed. */
	private boolean isSectionCollapsed(String label) {
		return collapsedSections.contains(label);
	}

	private void addInlineRow(String text, Runnable onDelete) {
		int deleteW = 20;
		var btn = Button.builder(Component.literal(SpellEditorLocalization.t("[x]")), b -> viewRefresh.interact(onDelete))
				.bounds(0, 0, deleteW, ROW_HEIGHT - 2).build();
		// customWidgetW > 0 means the widget should be right-aligned with this exact width
		// The label text fills the remaining space on the left
		rows.add(new EditorRow(text, btn, false, deleteW));
	}

	// --- Dropdown overlay ---

	private void flushActiveEditBoxes() {
		for (EditBox editBox : exprEditBoxes) {
			if (editBox.isFocused()) {
				String text = editBox.getValue().trim();
				if (!text.isEmpty()) {
					// 强制失焦以提交最新输入
					editBox.setFocused(false);
				}
			}
		}
	}

	private void openDropdown(String[] ids, String[] options, int selected, Consumer<Integer> onSelect, int triggerRowIndex) {
		if (options.length == 0) return;
		List<EditorCatalogTree.Entry> entries = new ArrayList<>();
		for (int i = 0; i < options.length; i++) entries.add(new EditorCatalogTree.Entry(ids[i], options[i], ""));
		openSelection(entries, selected < 0 ? "" : ids[selected], false, rows.get(triggerRowIndex).widget(),
				id -> onSelect.accept(java.util.Arrays.asList(ids).indexOf(id)));
	}

	private void openSelection(List<EditorCatalogTree.Entry> entries, String current, boolean directory,
			AbstractWidget anchor, Consumer<String> onSelect) {
		flushActiveEditBoxes();
		closeStringCompletion();
		closeExprCompletion();
		catalogTarget = anchor;
		Consumer<String> selected = id -> {
			closeCatalogPicker();
			viewRefresh.interact(() -> onSelect.accept(id));
		};
		catalogPicker = directory ? new EditorCatalogPicker(entries, current, selected)
				: EditorCatalogPicker.choices(entries, current, selected);
		anchorCatalogPicker();
	}

	private static String resourceFolder(String value) {
		if (!value.contains(":")) return "";
		ResourceLocation id = ResourceLocation.tryParse(value);
		if (id == null) return "";
		int slash = id.getPath().lastIndexOf('/');
		return id.getNamespace() + (slash < 0 ? "" : "/" + id.getPath().substring(0, slash));
	}

	// --- Layout ---

	private void layoutWidgets() {
		// Clamp scrollOffset after rebuild: content may have shrunk
		int maxScroll = getContentMaxScroll();
		if (scrollOffset > maxScroll) {
			scrollOffset = maxScroll;
		}
		for (int i = 0; i < rows.size(); i++) {
			int rowY = y + getRowY(i) - scrollOffset;
			var row = rows.get(i);
			if (row.fullWidth()) {
				row.widget().setX(x + PADDING);
				row.widget().setWidth(w - PADDING * 2);
			} else {
				int widgetW = row.customWidgetW() > 0 ? row.customWidgetW() : (w - LABEL_WIDTH - PADDING * 3);
				int widgetX = x + w - PADDING - widgetW;
				if (row.customWidgetW() <= 0) {
					widgetX = x + LABEL_WIDTH + PADDING * 2;
				}
				row.widget().setX(widgetX);
				row.widget().setWidth(widgetW);
			}
			row.widget().setY(rowY);
			row.widget().visible = widgetsVisible && !row.sectionHeader()
					&& rowY >= y && rowY + getRowHeight(i) <= y + h;
			if (!widgetsRegistered) {
				addWidget.accept(row.widget());
			}
		}
		widgetsRegistered = true;
		ensureVanillaCommandSuggestions(commandEditBox);
	}

	// --- Rendering ---

	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		render(guiGraphics, mouseX, mouseY, partialTick, true);
	}

	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, boolean renderDropdown) {
		Font font = Minecraft.getInstance().font;

		// Panel background
		guiGraphics.fill(x, y, x + w, y + h, 0xCC1a1a2e);
		guiGraphics.fill(x, y, x + 1, y + h, 0xFF444466);

		if (typeSelectorMode) {
			guiGraphics.drawString(font, SpellEditorLocalization.t("Add Action"), x + PADDING, y + PADDING + 2, 0xFFFFCC44, false);
			for (int i = 0; i < rows.size(); i++) {
				int rowY = y + getRowY(i) - scrollOffset;
				int rowH = getRowHeight(i);
				var row = rows.get(i);
				boolean visible = rowY >= y && rowY + rowH <= y + h;
				// Section headers are drawn directly; their placeholder widget must stay
				// hidden or it renders as a blank disabled button where the folder title
				// should be.
				row.widget().visible = visible && !row.sectionHeader();
				if (visible && row.sectionHeader()) {
					int sectionColor = getSectionHeaderColor(row.depth());
					int separatorColor = (sectionColor & 0x00FFFFFF) | 0x80000000;
					guiGraphics.fill(x + PADDING, rowY, x + w - PADDING, rowY + 1, separatorColor);
					guiGraphics.drawString(font, SpellEditorLocalization.t(row.label()),
							x + PADDING, rowY + 3, sectionColor, false);
				}
			}
			renderScrollbar(guiGraphics);
			if (renderDropdown && isCatalogPickerOpen()) {
				this.renderDropdown(guiGraphics, mouseX, mouseY);
			}
			return;
		}

		// Title
		String title = currentAction == null ? SpellEditorLocalization.t("Select an action") : actionTypeName(currentAction);

		if (currentAction == null) {
			guiGraphics.drawString(font, title, x + PADDING, y + PADDING + 2, 0xFFFFCC44, false);
			guiGraphics.drawString(font, SpellEditorLocalization.t("Click an action in"), x + PADDING, y + 30, 0xFF888888, false);
			guiGraphics.drawString(font, SpellEditorLocalization.t("the list below to"), x + PADDING, y + 42, 0xFF888888, false);
			guiGraphics.drawString(font, SpellEditorLocalization.t("edit its properties"), x + PADDING, y + 54, 0xFF888888, false);
			return;
		}

		// Favorite + Disable/Enable + Delete buttons (top right)
		boolean isDisabled = currentAction instanceof SpellActions.DisabledAction;
		String favoriteText = "[" + Component.translatable("youkaishomecoming.spell_editor.favorite").getString() + "]";
		String toggleText = SpellEditorLocalization.t(isDisabled ? "[Enable]" : "[Disable]");
		String deleteText = SpellEditorLocalization.t("[Delete]");
		int deleteX = x + w - font.width(deleteText) - PADDING;
		int toggleX = deleteX - font.width(toggleText) - 6;
		int favoriteX = toggleX - font.width(favoriteText) - 6;
		guiGraphics.enableScissor(x, y, x + w, y + ROW_HEIGHT);
		guiGraphics.drawString(font, font.plainSubstrByWidth(title, Math.max(0, favoriteX - x - PADDING * 2)),
				x + PADDING, y + PADDING + 2, 0xFFFFCC44, false);

		boolean favoriteHovered = mouseX >= favoriteX && mouseX < favoriteX + font.width(favoriteText)
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12;
		guiGraphics.drawString(font, favoriteText, favoriteX, y + PADDING + 2,
				favoriteHovered ? 0xFFFFCC44 : 0xFF88CCFF, false);

		boolean toggleHovered = mouseX >= toggleX && mouseX < toggleX + font.width(toggleText)
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12;
		guiGraphics.drawString(font, toggleText, toggleX, y + PADDING + 2,
				toggleHovered ? 0xFFFFCC44 : (isDisabled ? 0xFF44AA44 : 0xFFAAAA44), false);

		boolean deleteHovered = mouseX >= deleteX && mouseX < x + w
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12;
		guiGraphics.drawString(font, deleteText, deleteX, y + PADDING + 2,
				deleteHovered ? 0xFFFF4444 : 0xFFAA4444, false);
		guiGraphics.disableScissor();

		if (rows.isEmpty()) {
			guiGraphics.drawString(font, SpellEditorLocalization.t("Read-only action"), x + PADDING, y + 30, 0xFF888888, false);
			return;
		}

		// Row labels
		String overrideTooltipText = null;
		String timingTooltipText = null;
		for (int i = 0; i < rows.size(); i++) {
			int rowY = y + getRowY(i) - scrollOffset;
			int rowH = getRowHeight(i);
			var row = rows.get(i);
			boolean visible = rowY >= y && rowY + rowH <= y + h;
			// Section header placeholders are always invisible; rendering is handled directly
			row.widget().visible = visible && !row.sectionHeader();
			if (visible) {
				if (row.sectionHeader()) {
					// Draw 1px separator line above section header at 50% opacity of section text color
					int sectionColor = getSectionHeaderColor(row.depth());
					int separatorColor = (sectionColor & 0x00FFFFFF) | 0x80000000; // 50% opacity
					guiGraphics.fill(x + PADDING, rowY, x + w - PADDING, rowY + 1, separatorColor);
					// Draw section header text (includes ▶/▼ prefix) colored by depth
					guiGraphics.drawString(font, SpellEditorLocalization.t(row.label()), x + PADDING, rowY + 3, sectionColor, false);
				} else if (!row.fullWidth() && !row.label().isEmpty()) {
					String rowLabel = SpellEditorLocalization.t(row.label());
					int labelX = x + PADDING;
					int labelY = rowY + 4;
					// 绘制求值时机徽标 (S / D / M)
					int badgeReserved = row.timing() != null ? 8 : 0;
					int maxLabelW = LABEL_WIDTH - badgeReserved - 2;
					String fittedLabel = font.width(rowLabel) > maxLabelW
							? font.plainSubstrByWidth(rowLabel, Math.max(0, maxLabelW - font.width(".."))) + ".."
							: rowLabel;

					if (row.overridden()) {
						// Overridden row: reduced opacity (50% alpha) and strikethrough
						int labelColor = 0x80BBBBBB; // ~50% opacity
						guiGraphics.drawString(font, fittedLabel, labelX, labelY, labelColor, false);
						// Draw 1px strikethrough line through the middle of the text
						int textWidth = font.width(fittedLabel);
						int strikeY = labelY + font.lineHeight / 2;
						guiGraphics.fill(labelX, strikeY, labelX + textWidth, strikeY + 1, labelColor);
						// Check if mouse is hovering over the label area for tooltip
						if (mouseX >= labelX && mouseX < labelX + textWidth
								&& mouseY >= rowY && mouseY < rowY + rowH) {
							overrideTooltipText = MoverOverrideResolver.getTooltip(getCurrentMover());
						}
					} else {
						guiGraphics.drawString(font, fittedLabel, labelX, labelY, 0xFFBBBBBB, false);
					}

					if (row.timing() != null) {
						EvaluationTiming timing = row.timing();
						String tag = timing.tag();
						int tagW = font.width(tag);
						int tagX = x + LABEL_WIDTH - tagW - 2;
						guiGraphics.drawString(font, tag, tagX, labelY, timing.color(), false);

						if (mouseX >= tagX - 2 && mouseX <= tagX + tagW + 2 && mouseY >= rowY && mouseY < rowY + rowH) {
							timingTooltipText = SpellEditorLocalization.t(timing.tooltipKey());
						}
					}
				}
			}
		}

		// Scrollbar for content area
		renderScrollbar(guiGraphics);

		// Render timing or override tooltip on top of other content
		if (timingTooltipText != null && !timingTooltipText.isEmpty()) {
			guiGraphics.renderTooltip(font, Component.translatable(timingTooltipText), mouseX, mouseY);
		} else if (overrideTooltipText != null && !overrideTooltipText.isEmpty()) {
			guiGraphics.renderTooltip(font, Component.literal(SpellEditorLocalization.t(overrideTooltipText)), mouseX, mouseY);
		}

		// Dropdown overlay (rendered last, on top of everything)
		if (renderDropdown && isCatalogPickerOpen()) {
			this.renderDropdown(guiGraphics, mouseX, mouseY);
		}
	}

	/** Returns a solid color for the depth indicator bar on the left edge. */
	@SuppressWarnings("unused")
	private static int getDepthBarColor(int depth) {
		return switch (depth) {
			case 1 -> 0xFF4488CC;
			case 2 -> 0xFF44CC66;
			case 3 -> 0xFFCC8844;
			case 4 -> 0xFF9944CC;
			default -> 0xFF888888;
		};
	}

	private void renderScrollbar(GuiGraphics g) {
		int maxScroll = getContentMaxScroll();
		if (maxScroll <= 0) return;
		int sbW = 4;
		int sbX = x + w - sbW;
		// Track
		g.fill(sbX, y, sbX + sbW, y + h, 0x33FFFFFF);
		// Thumb
		int trackH = h - 2;
		int contentH = maxScroll + h;
		int thumbH = Math.max(10, trackH * h / contentH);
		int thumbY = y + 1 + (int) ((long) (trackH - thumbH) * scrollOffset / maxScroll);
		g.fill(sbX + 1, thumbY, sbX + sbW - 1, thumbY + thumbH, 0x88AAAACC);
	}

	/**
	 * Render only the dropdown overlay. Called from SpellPreviewScreen after super.render()
	 * to ensure the dropdown draws on top of all widgets.
	 */
	/** Optional callback for variable jump (Ctrl+Click on $var). */
	private java.util.function.Consumer<String> onVariableJump;
	/** Optional callback for toggle disable. */
	private Runnable onToggleDisable;
	private Runnable onFavoriteAction;
	private Supplier<List<ActionFavoriteStore.Favorite>> favoritesSupplier = List::of;
	private Consumer<ActionFavoriteStore.Favorite> onFavoriteSelected = ignored -> {};
	private Consumer<ActionFavoriteStore.Favorite> onFavoriteRemoved = ignored -> {};

	public void setFavoriteCallbacks(Runnable onFavoriteAction,
			Supplier<List<ActionFavoriteStore.Favorite>> favoritesSupplier,
			Consumer<ActionFavoriteStore.Favorite> onSelected, Consumer<ActionFavoriteStore.Favorite> onRemoved) {
		this.onFavoriteAction = onFavoriteAction;
		this.favoritesSupplier = favoritesSupplier;
		this.onFavoriteSelected = onSelected;
		this.onFavoriteRemoved = onRemoved;
	}

	public void setVariableJumpCallback(java.util.function.Consumer<String> callback) {
		this.onVariableJump = callback;
	}

	public void setToggleDisableCallback(Runnable callback) {
		this.onToggleDisable = callback;
	}

	public void renderDropdown(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		if (isCatalogPickerOpen()) {
			anchorCatalogPicker();
			catalogPicker.render(guiGraphics, mouseX, mouseY);
			return;
		}
		Font font = Minecraft.getInstance().font;
		if (commandSuggestions != null) {
			int offsetY = commandSuggestionOffsetY();
			guiGraphics.pose().pushPose();
			guiGraphics.pose().translate(0, offsetY, 250);
			commandSuggestions.render(guiGraphics, mouseX, mouseY - offsetY);
			guiGraphics.pose().popPose();
		}
		// Red underline for invalid expressions, blue underline for $variables
		for (var eb : exprEditBoxes) {
			String text = eb.getValue().trim();
			if (!text.isEmpty()) {
				boolean valid = NumberExprParser.parse(text) != null
						|| FormulaExpr.parse(sanitizeFormulaForValidation(text)) != null
						|| FormulaExpr.parseRich(sanitizeFormulaForValidation(text)) != null;
				if (!valid) {
					int ex = eb.getX();
					int ey = eb.getY() + eb.getHeight();
					int ew = eb.getWidth();
					guiGraphics.pose().pushPose();
					guiGraphics.pose().translate(0, 0, 200);
					guiGraphics.fill(ex, ey, ex + ew, ey + 2, 0xFFFF4444);
					guiGraphics.pose().popPose();
				}
			}
			// Variable highlighting is now handled by EditBox.setFormatter() — no overlay needed
		}

		renderStringDropdownArrows(guiGraphics, mouseX, mouseY);
		doRenderStringCompletion(guiGraphics, mouseX, mouseY);
		doRenderExprCompletion(guiGraphics, mouseX, mouseY);
	}

	private void renderStringDropdownArrows(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		if (stringCompletionSuppliers.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		guiGraphics.pose().pushPose();
		guiGraphics.pose().translate(0, 0, 210);
		for (EditBox editBox : stringCompletionSuppliers.keySet()) {
			if (!editBox.visible) {
				continue;
			}
			int arrowX = editBox.getX() + editBox.getWidth() - STRING_DROPDOWN_W;
			int arrowY = editBox.getY() + 1;
			int arrowH = editBox.getHeight() - 2;
			boolean hovered = mouseX >= arrowX && mouseX < editBox.getX() + editBox.getWidth()
					&& mouseY >= editBox.getY() && mouseY < editBox.getY() + editBox.getHeight();
			guiGraphics.fill(arrowX, arrowY, editBox.getX() + editBox.getWidth() - 1,
					arrowY + arrowH, hovered ? 0x66556688 : 0x44334455);
			guiGraphics.drawString(font, "\u25BE", arrowX + 4, editBox.getY() + 4,
					hovered ? 0xFFFFDD66 : 0xFFBBBBCC, false);
		}
		guiGraphics.pose().popPose();
	}

	private EditBox getStringDropdownTarget(double mouseX, double mouseY) {
		for (EditBox editBox : stringCompletionSuppliers.keySet()) {
			if (!editBox.visible) {
				continue;
			}
			int arrowX = editBox.getX() + editBox.getWidth() - STRING_DROPDOWN_W;
			if (mouseX >= arrowX && mouseX < editBox.getX() + editBox.getWidth()
					&& mouseY >= editBox.getY() && mouseY < editBox.getY() + editBox.getHeight()) {
				return editBox;
			}
		}
		return null;
	}

	private EditBox getListCompletionTarget(double mouseX, double mouseY) {
		for (EditBox editBox : listCompletionTargets) {
			if (!editBox.visible) {
				continue;
			}
			if (mouseX >= editBox.getX() && mouseX < editBox.getX() + editBox.getWidth()
					&& mouseY >= editBox.getY() && mouseY < editBox.getY() + editBox.getHeight()) {
				return editBox;
			}
		}
		return null;
	}

	// --- Mouse handling ---

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (isCatalogPickerOpen()) {
			anchorCatalogPicker();
			return catalogPicker.mouseClicked(mouseX, mouseY, button);
		}
		if (commandSuggestions != null && commandSuggestions.mouseClicked(
				mouseX, mouseY - commandSuggestionOffsetY(), button)) {
			return true;
		}
		// Ctrl+Click on expression EditBox → find $variable under cursor and jump to definition
		if (button == 0 && net.minecraft.client.gui.screens.Screen.hasControlDown() && onVariableJump != null) {
			for (var eb : exprEditBoxes) {
				if (mouseX >= eb.getX() && mouseX < eb.getX() + eb.getWidth()
						&& mouseY >= eb.getY() && mouseY < eb.getY() + eb.getHeight()) {
					// Find cursor position in text, then check if it's inside a $var token
					String display = eb.getValue();
					// Approximate char index from click X
					Font font = Minecraft.getInstance().font;
					int relX = (int) mouseX - eb.getX() - 4;
					int charIdx = 0;
					for (int ci = 0; ci < display.length(); ci++) {
						if (font.width(display.substring(0, ci + 1)) > relX) break;
						charIdx = ci + 1;
					}
					// Search backwards for $ sign
					int dollar = -1;
					for (int s = charIdx; s >= 0; s--) {
						if (s < display.length() && display.charAt(s) == '$') { dollar = s; break; }
					}
					if (dollar >= 0) {
						int nameStart = dollar + 1;
						int nameEnd = nameStart;
						while (nameEnd < display.length() && (Character.isLetterOrDigit(display.charAt(nameEnd)) || display.charAt(nameEnd) == '_')) nameEnd++;
						if (nameEnd > nameStart && charIdx >= dollar && charIdx <= nameEnd) {
							String varName = display.substring(nameStart, nameEnd);
							onVariableJump.accept(varName);
							return true;
						}
					}
				}
			}
		}
		// Handle string completion overlay
		if (stringCompletionItems != null) {
			if (stringCompletionTarget == null) {
				closeStringCompletion();
				return true;
			}
			if (button == 0) {
				int[] bounds = computeCompletionBounds(stringCompletionTarget, stringCompletionItems.size());
				int cx = bounds[0], cy = bounds[1], cw = bounds[2], totalH = bounds[3];
				int itemH = DROPDOWN_ITEM_H;
				int itemCount = stringCompletionItems.size();
				int visibleItems = bounds[4];
				int scrollbarW = itemCount > visibleItems ? 6 : 0;
				int contentW = cw - scrollbarW;

				if (mouseX >= cx && mouseX < cx + contentW && mouseY >= cy && mouseY < cy + totalH) {
					int idx = (int) ((mouseY - cy) / itemH) + stringCompletionScrollOffset;
					if (idx >= 0 && idx < itemCount) {
						stringCompletionHoverIndex = idx;
						if (stringCompletionItems.get(idx).folder()) {
							toggleCompletionFolder(stringCompletionTarget, stringCompletionItems.get(idx).folderKey());
						} else {
							applyStringCompletion();
						}
						return true;
					}
				}
				if (listCompletionTargets.contains(stringCompletionTarget)
						&& mouseX >= stringCompletionTarget.getX()
						&& mouseX < stringCompletionTarget.getX() + stringCompletionTarget.getWidth()
						&& mouseY >= stringCompletionTarget.getY()
						&& mouseY < stringCompletionTarget.getY() + stringCompletionTarget.getHeight()) {
					return false;
				}
				closeStringCompletion();
				return true;
			}
			return true;
		}

		// Handle expression completion overlay
		if (exprCompletionItems != null) {
			if (button == 0) {
				int[] bounds = computeCompletionBounds(exprCompletionTarget, exprCompletionItems.size());
				int cx = bounds[0], cy = bounds[1], cw = bounds[2], totalH = bounds[3];
				int itemH = DROPDOWN_ITEM_H;
				int itemCount = exprCompletionItems.size();
				int scrollbarW = itemCount > bounds[4] ? 6 : 0;
				int contentW = cw - scrollbarW;

				if (mouseX >= cx && mouseX < cx + contentW && mouseY >= cy && mouseY < cy + totalH) {
					int idx = (int) ((mouseY - cy) / itemH) + exprCompletionScrollOffset;
					if (idx >= 0 && idx < itemCount) {
						exprCompletionHoverIndex = idx;
						applyExprCompletion();
						return true;
					}
				}
				closeExprCompletion();
				return true;
			}
			return true;
		}

		// Handle dropdown overlay first
		if (button == 0) {
			EditBox listTarget = getListCompletionTarget(mouseX, mouseY);
			if (listTarget != null) {
				return openStringDropdown(listTarget);
			}
			EditBox stringDropdownTarget = getStringDropdownTarget(mouseX, mouseY);
			if (stringDropdownTarget != null) {
				openStringDropdown(stringDropdownTarget);
				return true;
			}
		}

		// 类型选择器没有 currentAction，但它同样有可折叠的分组表头，
		// 必须在下面的 currentAction 守卫之前处理，否则文件夹永远展不开。
		if (button == 0 && typeSelectorMode && toggleSectionHeaderAt(mouseX, mouseY)) {
			return true;
		}

		if (button != 0 || currentAction == null || !isMouseOver(mouseX, mouseY)) return false;

		// Scrollbar click detection
		int maxScroll = getContentMaxScroll();
		if (maxScroll > 0 && isMouseOver(mouseX, mouseY)) {
			int sbW = 4;
			int sbX = x + w - sbW;
			if (mouseX >= sbX && mouseX < sbX + sbW) {
				scrollbarDragging = true;
				updateScrollbarDrag(mouseY);
				return true;
			}
		}

		// Section header click detection
		if (toggleSectionHeaderAt(mouseX, mouseY)) {
			return true;
		}

		Font font = Minecraft.getInstance().font;

		// Handle [Disable]/[Enable] button
		boolean isDisabled = currentAction instanceof SpellActions.DisabledAction;
		String favoriteText = "[" + Component.translatable("youkaishomecoming.spell_editor.favorite").getString() + "]";
		String toggleText = SpellEditorLocalization.t(isDisabled ? "[Enable]" : "[Disable]");
		String deleteText = SpellEditorLocalization.t("[Delete]");
		int deleteX = x + w - font.width(deleteText) - PADDING;
		int toggleX = deleteX - font.width(toggleText) - 6;
		int favoriteX = toggleX - font.width(favoriteText) - 6;
		if (mouseX >= favoriteX && mouseX < favoriteX + font.width(favoriteText)
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12) {
			if (onFavoriteAction != null) onFavoriteAction.run();
			return true;
		}
		if (mouseX >= toggleX && mouseX < toggleX + font.width(toggleText)
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12) {
			if (onToggleDisable != null) onToggleDisable.run();
			return true;
		}

		// Handle [Delete] button
		if (mouseX >= deleteX && mouseX < x + w
				&& mouseY >= y + PADDING && mouseY < y + PADDING + 12) {
			onDeleteAction.run();
			return true;
		}
		return false;
	}

	private int getContentMaxScroll() {
		int totalHeight = PADDING + ROW_HEIGHT; // title row
		for (int i = 0; i < rows.size(); i++) {
			totalHeight += getRowHeight(i);
		}
		return Math.max(0, totalHeight - h);
	}

	/** Row height depends on whether it's a section header (14px) or normal row (20px). */
	private int getRowHeight(int rowIndex) {
		return rows.get(rowIndex).sectionHeader() ? SECTION_HEADER_HEIGHT : ROW_HEIGHT;
	}

	/** Cumulative Y position for row i, accounting for variable row heights. */
	private int getRowY(int rowIndex) {
		int cumY = PADDING + ROW_HEIGHT; // title row
		for (int i = 0; i < rowIndex; i++) {
			cumY += getRowHeight(i);
		}
		return cumY;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
		if (isCatalogPickerOpen()) return catalogPicker.mouseScrolled(delta);
		if (commandSuggestions != null && commandSuggestions.mouseScrolled(delta)) {
			return true;
		}
		if (stringCompletionItems != null) {
			int visible = getStringCompletionVisibleItems();
			int maxScroll = Math.max(0, stringCompletionItems.size() - visible);
			stringCompletionScrollOffset = Math.max(0, Math.min(maxScroll,
					stringCompletionScrollOffset - (int) (delta * 3)));
			return true;
		}
		if (exprCompletionItems != null && exprCompletionTarget != null) {
			int visible = computeCompletionBounds(exprCompletionTarget, exprCompletionItems.size())[4];
			int maxScroll = Math.max(0, exprCompletionItems.size() - visible);
			exprCompletionScrollOffset = Math.max(0, Math.min(maxScroll,
					exprCompletionScrollOffset - (int) (delta * 3)));
			return true;
		}
		if (isMouseOver(mouseX, mouseY)) {
			int maxScroll = getContentMaxScroll();
			// Smooth scroll: 8px per notch (matching ActionListPanel feel)
			int step = 8;
			scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) (delta * step)));
			layoutWidgets();
			return true;
		}
		return false;
	}

	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (isCatalogPickerOpen()) return catalogPicker.mouseDragged(mouseX, mouseY, button, dragX, dragY);
		if (scrollbarDragging && button == 0) {
			updateScrollbarDrag(mouseY);
			return true;
		}
		return false;
	}

	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (isCatalogPickerOpen()) return catalogPicker.mouseReleased(mouseX, mouseY, button);
		if (scrollbarDragging && button == 0) {
			scrollbarDragging = false;
			return true;
		}
		return false;
	}

	private void updateScrollbarDrag(double mouseY) {
		int maxScroll = getContentMaxScroll();
		if (maxScroll <= 0) return;
		int trackH = h - 2;
		int contentH = maxScroll + h;
		int thumbH = Math.max(10, trackH * h / contentH);
		int thumbTravel = trackH - thumbH;
		if (thumbTravel <= 0) return;
		double relY = mouseY - (y + 1) - thumbH / 2.0;
		double ratio = relY / thumbTravel;
		ratio = Math.max(0, Math.min(1, ratio));
		scrollOffset = (int) (ratio * maxScroll);
		layoutWidgets();
	}

	/**
	 * Handle key presses. Returns true if the key was consumed (e.g., Escape closes dropdown).
	 */
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (isCatalogPickerOpen()) return catalogPicker.keyPressed(keyCode, scanCode, modifiers);
		if (commandSuggestions != null && commandSuggestions.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if (stringCompletionItems != null) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				closeStringCompletion();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_ENTER) {
				applyStringCompletion();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_UP) {
				if (stringCompletionHoverIndex > 0) stringCompletionHoverIndex--;
				stringCompletionKeyboardNavigation = true;
				ensureStringCompletionHoverVisible();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN) {
				if (stringCompletionHoverIndex < stringCompletionItems.size() - 1) stringCompletionHoverIndex++;
				stringCompletionKeyboardNavigation = true;
				ensureStringCompletionHoverVisible();
				return true;
			}
			closeStringCompletion();
			return false;
		}

		// Handle expression completion overlay
		if (exprCompletionItems != null) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				closeExprCompletion();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_ENTER) {
				applyExprCompletion();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_UP) {
				if (exprCompletionHoverIndex > 0) exprCompletionHoverIndex--;
				ensureExprCompletionHoverVisible();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN) {
				if (exprCompletionHoverIndex < exprCompletionItems.size() - 1) exprCompletionHoverIndex++;
				ensureExprCompletionHoverVisible();
				return true;
			}
			closeExprCompletion();
			return false;
		}

		// Tab in an expression editbox → open completion
		if (keyCode == GLFW.GLFW_KEY_TAB && exprCompletionTarget != null) {
			return true;
		}

		if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_TAB ||
				keyCode == GLFW.GLFW_KEY_SPACE && net.minecraft.client.gui.screens.Screen.hasControlDown()) {
			if (Minecraft.getInstance().screen != null &&
					Minecraft.getInstance().screen.getFocused() instanceof EditBox editBox &&
					stringCompletionSuppliers.containsKey(editBox)) {
				return openStringCompletion(editBox);
			}
		}

		return false;
	}

	/**
	 * Called from SpellPreviewScreen when Tab is pressed in an EditBox.
	 */
	public boolean handleTabCompletion(EditBox editBox) {
		if (editBox == commandEditBox) return requestVanillaCommandSuggestions(editBox);
		if (stringCompletionSuppliers.containsKey(editBox)) {
			return openStringCompletion(editBox);
		}
		if (!exprEditBoxes.contains(editBox)) return false;
		String text = editBox.getValue();
		int cursor = editBox.getCursorPosition();
		int tokenStart = cursor;
		while (tokenStart > 0 && (Character.isLetterOrDigit(text.charAt(tokenStart - 1)) || text.charAt(tokenStart - 1) == '_')) {
			tokenStart--;
		}
		String prefix = text.substring(tokenStart, cursor).toLowerCase();
		List<String> matches = new ArrayList<>();
		boolean variable = tokenStart > 0 && text.charAt(tokenStart - 1) == '$';
		String[] candidates = variable ? new String[]{"track_tick", "cycles_left", "emitter_tick",
				"health_fraction", "caster_health", "mirror_radius", "mirror_speed", "mirror_turn"} : EXPR_FUNCTIONS;
		for (String fn : candidates) {
			if (prefix.isEmpty() || fn.toLowerCase().startsWith(prefix)) {
				matches.add(fn);
			}
		}
		if (matches.isEmpty()) return false;
		exprCompletionTarget = editBox;
		exprCompletionInsertStart = tokenStart;
		exprCompletionMatches = List.copyOf(matches);
		exprCompletionGrouped = prefix.isEmpty();
		rebuildExprCompletionItems();
		exprCompletionHoverIndex = 0;
		exprCompletionScrollOffset = 0;
		return true;
	}

	private void rebuildExprCompletionItems() {
		if (!exprCompletionGrouped) {
			exprCompletionItems = exprCompletionMatches.stream()
					.map(value -> new ExprCompletionItem(value, getFuncDisplayName(value), false, "", 0))
					.toList();
			return;
		}
		Map<String, List<String>> groups = new java.util.LinkedHashMap<>();
		for (String value : exprCompletionMatches) {
			groups.computeIfAbsent(exprCompletionGroup(value), ignored -> new ArrayList<>()).add(value);
		}
		List<ExprCompletionItem> items = new ArrayList<>();
		for (var entry : groups.entrySet()) {
			String group = entry.getKey();
			boolean expanded = EXPANDED_EXPR_COMPLETION_GROUPS.contains(group);
			String icon = expanded ? "\u25BC " : "\u25B6 ";
			items.add(new ExprCompletionItem(null,
					icon + group + " (" + entry.getValue().size() + ")", true, group, 0));
			if (expanded) {
				for (String value : entry.getValue()) {
					items.add(new ExprCompletionItem(value, getFuncDisplayName(value), false, group, 1));
				}
			}
		}
		exprCompletionItems = items;
	}

	private static String exprCompletionGroup(String value) {
		if (KNOWN_FUNCTIONS.contains(value)) return "Functions";
		if (value.startsWith("source_")) return "source_...";
		if (value.startsWith("target_")) return "target_...";
		if (value.startsWith("caster_")) return "caster_...";
		if (value.startsWith("hit_")) return "hit_...";
		if (value.startsWith("movement_")) return "movement_...";
		if (value.startsWith("start_")) return "laser geometry";
		if (value.equals("vx") || value.equals("vy") || value.equals("vz")) return "Aliases";
		return "Context";
	}

	public boolean isMouseOver(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	public int getActionIndex() {
		return actionIndex;
	}

	public SpellAction getCurrentAction() {
		return currentAction;
	}

	// --- Condition helpers ---

	private static String getConditionType(SpellCondition cond) {
		String id = SpellConditions.getTypeId(cond);
		return id != null ? id : "always";
	}

	private static SpellCondition createDefaultCondition(String type) {
		return switch (type) {
			case "tick_interval" -> new SpellConditions.TickInterval(20, 0);
			case "health_below" -> new SpellConditions.HealthBelow(0.5f);
			case "health_above" -> new SpellConditions.HealthAbove(0.5f);
			case "tick_elapsed" -> new SpellConditions.TickElapsed(100);
			case "distance_above" -> new SpellConditions.DistanceAbove(10);
			case "distance_below" -> new SpellConditions.DistanceBelow(5);
			case "hit_count" -> new SpellConditions.HitCountCondition(3);
			case "target_on_ground" -> new SpellConditions.TargetOnGround();
			case "target_speed" -> new SpellConditions.TargetSpeed(0.1, ">");
			case "random_chance" -> new SpellConditions.RandomChance(0.5f);
			case "target_health_below" -> new SpellConditions.TargetHealthBelow(0.5f);
			case "target_health_above" -> new SpellConditions.TargetHealthAbove(0.5f);
			case "target_is_flying" -> new SpellConditions.TargetIsFlying();
			case "target_is_fallflying" -> new SpellConditions.TargetIsFallFlying();
			case "caster_low_speed" -> new SpellConditions.CasterLowSpeed();
			case "hit_entity_is_player" -> new SpellConditions.HitEntityIsPlayer();
			case "dynamic_tick_interval" -> new SpellConditions.DynamicTickInterval(
					NumberProvider.constant(60), NumberProvider.constant(0));
			case "entity_trait" -> new SpellConditions.EntityTrait("is_lunatic");
			case "entity_flag" -> new SpellConditions.EntityFlagCondition(4);
			case "compare" -> new SpellConditions.CompareNumbers(
					new NumberProviders.PhaseTick(), "<", NumberProvider.constant(100));
			case "variable_check" -> new SpellConditions.VariableCheck("kind", "==", 0);
			case "difficulty_equals" -> new SpellConditions.DifficultyEquals(3);
			case "difficulty_above" -> new SpellConditions.DifficultyAbove(2);
			case "not" -> new SpellConditions.NotCondition(new SpellConditions.AlwaysCondition(true));
			case "and" -> new SpellConditions.AndCondition(List.of(
					new SpellConditions.TickInterval(20, 0),
					new SpellConditions.AlwaysCondition(true)));
			case "or" -> new SpellConditions.OrCondition(List.of(
					new SpellConditions.AlwaysCondition(true),
					new SpellConditions.AlwaysCondition(false)));
			default -> new SpellConditions.AlwaysCondition(true);
		};
	}

	// --- Utility ---

	private static String difficultyName(int id) {
		return switch (id) {
			case 0 -> "PEACEFUL";
			case 1 -> "EASY";
			case 2 -> "NORMAL";
			case 3 -> "HARD";
			default -> "NORMAL";
		};
	}

	private static int difficultyId(String name) {
		return switch (name) {
			case "PEACEFUL" -> 0;
			case "EASY" -> 1;
			case "NORMAL" -> 2;
			case "HARD" -> 3;
			default -> 2;
		};
	}

	static String actionTypeName(SpellAction action) {
		return SpellEditorLocalization.actionName(action);
	}

	private static String formatNumber(double value) {
		if (value == (long) value) return String.valueOf((long) value);
		return String.format("%.2f", value);
	}

	private static <E extends Enum<E>> String formatEnum(E value) {
		return value.name().toLowerCase().replace('_', ' ');
	}

	/**
	 * Creates a minimal invisible widget used as a placeholder for section header rows.
	 * Does not render anything but occupies space for layout and hit-testing purposes.
	 * Section header text is rendered directly by the panel's render method.
	 */
	private static AbstractWidget createInvisiblePlaceholder(int width, int height) {
		var placeholder = new AbstractWidget(0, 0, width, height, Component.empty()) {
			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
			@Override
			protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) { }
		};
		placeholder.active = false;
		return placeholder;
	}

	public enum EvaluationTiming {
		SNAPSHOT("S", 0xFF88AAFF, "youkaishomecoming.spell_editor.timing.snapshot"),
		PROJECTILE_TICK("D", 0xFF66FF88, "youkaishomecoming.spell_editor.timing.dynamic"),
		MIXED("M", 0xFFFFD700, "youkaishomecoming.spell_editor.timing.mixed");

		private final String tag;
		private final int color;
		private final String tooltipKey;

		EvaluationTiming(String tag, int color, String tooltipKey) {
			this.tag = tag;
			this.color = color;
			this.tooltipKey = tooltipKey;
		}

		public String tag() { return tag; }
		public int color() { return color; }
		public String tooltipKey() { return tooltipKey; }
	}

	private record EditorRow(String label, AbstractWidget widget, boolean fullWidth, int customWidgetW, int depth, boolean sectionHeader, boolean overridden, @Nullable EvaluationTiming timing) {
		EditorRow(String label, AbstractWidget widget) {
			this(label, widget, false, -1, 0, false, false, null);
		}
		EditorRow(String label, AbstractWidget widget, boolean fullWidth) {
			this(label, widget, fullWidth, -1, 0, false, false, null);
		}
		EditorRow(String label, AbstractWidget widget, boolean fullWidth, int customWidgetW) {
			this(label, widget, fullWidth, customWidgetW, 0, false, false, null);
		}
		EditorRow(String label, AbstractWidget widget, boolean fullWidth, int customWidgetW, int depth, boolean sectionHeader, boolean overridden) {
			this(label, widget, fullWidth, customWidgetW, depth, sectionHeader, overridden, null);
		}
	}

	// --- AimMode helpers ---

	private static String getAimModeType(AimMode mode) {
		String id = AimMode.AimModes.getTypeId(mode);
		return id != null ? id : "target";
	}

	private static AimMode createDefaultAimMode(String type) {
		return switch (type) {
			case "target" -> new AimMode.AimModes.Target();
			case "direction_to_target" -> new AimMode.AimModes.DirectionToTarget();
			case "fixed" -> new AimMode.AimModes.FixedDirection(new net.minecraft.world.phys.Vec3(0, 0, 1));
			case "caster_facing" -> new AimMode.AimModes.CasterFacing();
			case "target_facing" -> new AimMode.AimModes.TargetFacing();
			case "source_direction" -> new AimMode.AimModes.SourceDirection();
			case "angle_offset" -> new AimMode.AimModes.AngleOffset(NumberProvider.constant(0));
			case "variable_angle" -> new AimMode.AimModes.VariableAngle("aim_angle");
			case "random_angle" -> new AimMode.AimModes.RandomAngle(NumberProvider.constant(360));
			default -> new AimMode.AimModes.Target();
		};
	}

	// --- String completion ---

	public EditorCatalogPicker selectionPopup() { return isCatalogPickerOpen() ? catalogPicker : null; }

	public boolean isCatalogPickerOpen() { return catalogPicker != null && catalogPicker.isOpen(); }

	public boolean charTyped(char character, int modifiers) {
		return isCatalogPickerOpen() && catalogPicker.charTyped(character, modifiers);
	}

	private boolean openCatalogPicker(EditBox target) {
		Supplier<List<String>> supplier = stringCompletionSuppliers.get(target);
		if (supplier == null) return false;
		List<String> options = supplier.get();
		if (options == null) options = List.of();
		boolean list = listCompletionTargets.contains(target);
		Function<String, String> folder = completionFolderFunctions.getOrDefault(target, ActionEditorPanel::resourceFolder);
		Function<String, String> label = completionLabelFunctions.getOrDefault(target,
				list ? this::listCompletionDisplayName : Function.identity());
		List<EditorCatalogTree.Entry> entries = options.stream().filter(value -> value != null && !value.isBlank())
				.map(value -> new EditorCatalogTree.Entry(value, label.apply(value), folder.apply(value))).toList();
		closeCatalogPicker();
		closeExprCompletion();
		closeStringCompletion();
		catalogTarget = target;
		Map<String, String> folderDefaults = modelCatalogTargets.contains(target)
				? YsmModelCatalogBridge.modelFolderDefaults(options) : Map.of();
		catalogPicker = new EditorCatalogPicker(entries, list ? "" : target.getValue(), folderDefaults, value -> {
			if (!list) closeCatalogPicker();
			String updated = list ? appendListCompletion(target.getValue(), value) : value;
			target.setValue(updated);
			target.setCursorPosition(list ? updated.length() : 0);
		});
		if (list) {
			catalogPicker.keepOpenOnSelection();
			catalogPicker.labelSuffix(id -> {
				int count = listTokenCounts(target.getValue()).getOrDefault(id, 0);
				return count == 0 ? "" : " x" + count;
			});
		}
		anchorCatalogPicker();
		return true;
	}

	private void anchorCatalogPicker() {
		if (catalogPicker != null && catalogTarget != null) catalogPicker.anchor(
				catalogTarget.getX(), catalogTarget.getY(), catalogTarget.getWidth(), catalogTarget.getHeight());
	}

	private void closeCatalogPicker() {
		if (catalogPicker != null) catalogPicker.close();
		catalogPicker = null;
		catalogTarget = null;
	}

	private boolean openStringCompletion(EditBox editBox) {
		if (editBox == commandEditBox) return requestVanillaCommandSuggestions(editBox);
		return openStringOptions(editBox, true);
	}

	private boolean openStringDropdown(EditBox editBox) {
		if (editBox == commandEditBox) return requestVanillaCommandSuggestions(editBox);
		return openCatalogPicker(editBox);
	}

	private boolean openStringOptions(EditBox editBox, boolean filterByPrefix) {
		if (catalogTargets.contains(editBox)) return openCatalogPicker(editBox);
		var supplier = stringCompletionSuppliers.get(editBox);
		if (supplier == null) {
			return false;
		}
		String text = editBox.getValue();
		int cursor = editBox.getCursorPosition();
		boolean wholeField = folderCompletionTargets.contains(editBox);
		int tokenStart = filterByPrefix && !wholeField ? stringTokenStart(text, cursor) : 0;
		int tokenEnd = filterByPrefix && !wholeField ? cursor : text.length();
		String prefix = filterByPrefix ? text.substring(tokenStart, cursor).toLowerCase(java.util.Locale.ROOT) : "";
		java.util.LinkedHashSet<String> matches = new java.util.LinkedHashSet<>();
		List<String> options = supplier.get();
		if (options == null) {
			return false;
		}
		for (String option : options) {
			if (option != null && !option.isBlank() && option.toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
				matches.add(option);
			}
		}
		for (String option : options) {
			if (option != null && !option.isBlank() && option.toLowerCase(java.util.Locale.ROOT).contains(prefix)) {
				matches.add(option);
			}
		}
		if (matches.isEmpty()) {
			return false;
		}
		if (folderCompletionTargets.contains(editBox)) {
			stringCompletionItems = buildFolderCompletionItems(editBox, matches);
		} else {
			stringCompletionItems = matches.stream()
					.map(value -> new StringCompletionItem(value, value, false, "", 0))
					.toList();
		}
		stringCompletionHoverIndex = 0;
		stringCompletionTarget = editBox;
		stringCompletionFilterByPrefix = filterByPrefix;
		stringCompletionInsertStart = tokenStart;
		stringCompletionInsertEnd = tokenEnd;
		stringCompletionScrollOffset = 0;
		return true;
	}

	private List<StringCompletionItem> buildFolderCompletionItems(EditBox target, Set<String> matches) {
		Function<String, String> folderFunction = completionFolderFunctions.get(target);
		Function<String, String> labelFunction = completionLabelFunctions.getOrDefault(target, Function.identity());
		if (folderFunction == null) {
			return matches.stream().map(value -> new StringCompletionItem(value, labelFunction.apply(value), false, "", 0)).toList();
		}
		Map<String, List<String>> grouped = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		List<String> rootValues = new ArrayList<>();
		for (String value : matches) {
			String folder = folderFunction.apply(value);
			if (folder == null || folder.isBlank()) rootValues.add(value);
			else grouped.computeIfAbsent(folder, ignored -> new ArrayList<>()).add(value);
		}
		// A unique filtered folder is useful as an implicit drill-down. Multiple
		// folders remain collapsed so a large catalog stays compact.
		Set<String> expandedFolders = expandedCompletionFolders.computeIfAbsent(target, ignored -> new HashSet<>());
		Set<String> manualFolders = manualCompletionFolders.computeIfAbsent(target, ignored -> new HashSet<>());
		if (grouped.size() == 1) {
			String onlyFolder = grouped.keySet().iterator().next();
			if (!manualFolders.contains(onlyFolder)) expandedFolders.add(onlyFolder);
		}
		List<StringCompletionItem> items = new ArrayList<>();
		rootValues.sort(String.CASE_INSENSITIVE_ORDER);
		for (String value : rootValues) {
			items.add(new StringCompletionItem(value, labelFunction.apply(value), false, "", 0));
		}
		for (var entry : grouped.entrySet()) {
			String folder = entry.getKey();
			List<String> values = entry.getValue();
			values.sort(String.CASE_INSENSITIVE_ORDER);
			boolean expanded = expandedFolders.contains(folder);
			String icon = expanded ? "\u25BC " : "\u25B6 ";
			items.add(new StringCompletionItem(null, icon + folder + " (" + values.size() + ")", true, folder, 0));
			if (expanded) {
				for (String value : values) {
					items.add(new StringCompletionItem(value, labelFunction.apply(value), false, folder, 1));
				}
			}
		}
		return items;
	}

	private void toggleCompletionFolder(EditBox target, String folder) {
		if (folder == null || folder.isBlank()) return;
		manualCompletionFolders.computeIfAbsent(target, ignored -> new HashSet<>()).add(folder);
		Set<String> expanded = expandedCompletionFolders.computeIfAbsent(target, ignored -> new HashSet<>());
		if (!expanded.remove(folder)) expanded.add(folder);
		if (target != null) {
			openStringOptions(target, stringCompletionFilterByPrefix);
		}
	}

	private static int stringTokenStart(String text, int cursor) {
		int tokenStart = Math.min(cursor, text.length());
		while (tokenStart > 0) {
			char c = text.charAt(tokenStart - 1);
			if (Character.isWhitespace(c) || c == ',' || c == ';' || c == '|') {
				break;
			}
			tokenStart--;
		}
		return tokenStart;
	}

	private void applyStringCompletion() {
		EditBox target = stringCompletionTarget;
		List<StringCompletionItem> items = stringCompletionItems;
		int hoverIndex = stringCompletionHoverIndex;
		int insertStart = stringCompletionInsertStart;
		int insertEnd = stringCompletionInsertEnd;
		if (items == null || target == null) return;
		if (hoverIndex < 0 || hoverIndex >= items.size()) return;
		StringCompletionItem item = items.get(hoverIndex);
		if (item.folder()) {
			toggleCompletionFolder(target, item.folderKey());
			return;
		}
		String chosen = item.value();
		String text = target.getValue();
		if (listCompletionTargets.contains(target)) {
			String newText = appendListCompletion(text, chosen);
			int newPos = newText.length();
			target.setValue(newText);
			target.setCursorPosition(newPos);
			try {
				var method = net.minecraft.client.gui.components.EditBox.class.getDeclaredMethod("setHighlightPos", int.class);
				method.setAccessible(true);
				method.invoke(target, newPos);
			} catch (Exception ignored) {}
			return;
		}
		int safeStart = Math.max(0, Math.min(insertStart, text.length()));
		int replaceEnd = insertEnd >= 0 ? Math.min(insertEnd, text.length()) : target.getCursorPosition();
		replaceEnd = Math.max(safeStart, Math.min(replaceEnd, text.length()));
		String newText = text.substring(0, safeStart) + chosen + text.substring(replaceEnd);
		int newPos = safeStart + chosen.length();
		target.setValue(newText);
		target.setCursorPosition(newPos);
		try {
			var method = net.minecraft.client.gui.components.EditBox.class.getDeclaredMethod("setHighlightPos", int.class);
			method.setAccessible(true);
			method.invoke(target, newPos);
		} catch (Exception ignored) {}
		closeStringCompletion();
	}

	private static String appendListCompletion(String text, String chosen) {
		String base = text == null ? "" : text.trim();
		while (base.endsWith(",") || base.endsWith(";") || base.endsWith("|")) {
			base = base.substring(0, base.length() - 1).trim();
		}
		if (base.isEmpty()) {
			return chosen;
		}
		return base + ", " + chosen;
	}

	private void closeStringCompletion() {
		closeCatalogPicker();
		stringCompletionItems = null;
		stringCompletionHoverIndex = -1;
		stringCompletionTarget = null;
		stringCompletionInsertStart = -1;
		stringCompletionInsertEnd = -1;
		stringCompletionScrollOffset = 0;
		stringCompletionKeyboardNavigation = false;
	}

	private int getStringCompletionVisibleItems() {
		if (stringCompletionItems == null || stringCompletionTarget == null) {
			return 1;
		}
		return computeCompletionBounds(stringCompletionTarget, stringCompletionItems.size())[4];
	}

	private void ensureStringCompletionHoverVisible() {
		if (stringCompletionItems == null) {
			return;
		}
		int visible = getStringCompletionVisibleItems();
		if (stringCompletionHoverIndex < stringCompletionScrollOffset) {
			stringCompletionScrollOffset = stringCompletionHoverIndex;
		} else if (stringCompletionHoverIndex >= stringCompletionScrollOffset + visible) {
			stringCompletionScrollOffset = stringCompletionHoverIndex - visible + 1;
		}
		int maxScroll = Math.max(0, stringCompletionItems.size() - visible);
		stringCompletionScrollOffset = Math.max(0, Math.min(maxScroll, stringCompletionScrollOffset));
	}

	private void doRenderStringCompletion(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		if (stringCompletionItems == null || stringCompletionTarget == null) return;
		Font font = Minecraft.getInstance().font;
		int itemCount = stringCompletionItems.size();
		int itemH = DROPDOWN_ITEM_H;
		int[] bounds = computeCompletionBounds(stringCompletionTarget, itemCount);
		int cx = bounds[0], cy = bounds[1], cw = bounds[2], totalH = bounds[3];
		int visibleItems = bounds[4];
		int maxScroll = Math.max(0, itemCount - visibleItems);
		stringCompletionScrollOffset = Math.max(0, Math.min(maxScroll, stringCompletionScrollOffset));
		int scrollbarW = itemCount > visibleItems ? 6 : 0;
		int contentW = cw - scrollbarW;
		boolean listMode = listCompletionTargets.contains(stringCompletionTarget);
		Map<String, Integer> selectedCounts = listMode ? listTokenCounts(stringCompletionTarget.getValue()) : Map.of();

		guiGraphics.pose().pushPose();
		guiGraphics.pose().translate(0, 0, 200);
		guiGraphics.fill(cx + 2, cy + 2, cx + cw + 2, cy + totalH + 2, 0x88000000);
		guiGraphics.fill(cx, cy, cx + cw, cy + totalH, 0xFF1a1a30);
		guiGraphics.fill(cx, cy, cx + cw, cy + 1, 0xFF666688);
		guiGraphics.fill(cx, cy + totalH - 1, cx + cw, cy + totalH, 0xFF666688);
		guiGraphics.fill(cx, cy, cx + 1, cy + totalH, 0xFF666688);
		guiGraphics.fill(cx + cw - 1, cy, cx + cw, cy + totalH, 0xFF666688);

		if (!stringCompletionKeyboardNavigation || mouseX != stringCompletionMouseX || mouseY != stringCompletionMouseY) {
			stringCompletionKeyboardNavigation = false;
			if (mouseX >= cx && mouseX < cx + contentW && mouseY >= cy && mouseY < cy + totalH) {
				int rawIdx = (mouseY - cy) / itemH + stringCompletionScrollOffset;
				if (rawIdx >= 0 && rawIdx < itemCount) stringCompletionHoverIndex = rawIdx;
			}
		}
		stringCompletionMouseX = mouseX;
		stringCompletionMouseY = mouseY;

		int visCount = Math.min(itemCount - stringCompletionScrollOffset, visibleItems);
		for (int i = 0; i < visCount; i++) {
			int optIdx = i + stringCompletionScrollOffset;
			if (optIdx >= itemCount) break;
			int iy = cy + i * itemH;
			if (iy + itemH > cy + totalH) break;
			boolean hovered = optIdx == stringCompletionHoverIndex;
			if (hovered) guiGraphics.fill(cx + 1, iy, cx + contentW - 1, iy + itemH, 0x44FFFFFF);
			StringCompletionItem item = stringCompletionItems.get(optIdx);
			int textX = cx + 4 + item.depth() * 10;
			if (item.folder()) {
				guiGraphics.drawString(font, item.label(), textX, iy + 4,
						hovered ? 0xFFFFDD66 : 0xFFFFCC88, false);
				continue;
			}
			String option = item.value();
			int selectedCount = selectedCounts.getOrDefault(option.toLowerCase(java.util.Locale.ROOT), 0);
			if (listMode) {
				String marker = selectedCount <= 0 ? "" : selectedCount == 1 ? "\u2713" : "x" + selectedCount;
				if (!marker.isEmpty()) {
					guiGraphics.drawString(font, marker, cx + 4, iy + 4,
							hovered ? 0xFFFFDD66 : 0xFFFFCC88, false);
				}
				textX = cx + 24;
			}
			String display = listMode ? listCompletionDisplayName(option) : item.label();
			guiGraphics.drawString(font, display, textX, iy + 4,
					hovered ? 0xFFFFDD66 : 0xFFDDDDDD, false);
		}
		if (itemCount > visibleItems) {
			int sbX = cx + cw - scrollbarW;
			guiGraphics.fill(sbX, cy, sbX + scrollbarW, cy + totalH, 0x33FFFFFF);
			int trackH = totalH - 2;
			int thumbH = Math.max(10, trackH * visibleItems / itemCount);
			int thumbTravel = trackH - thumbH;
			if (thumbTravel > 0) {
				int thumbY = cy + 1 + thumbTravel * stringCompletionScrollOffset / Math.max(1, maxScroll);
				guiGraphics.fill(sbX + 1, thumbY, sbX + scrollbarW - 1, thumbY + thumbH, 0xAAAAAACC);
			}
		}
		if (stringCompletionTarget == spellTitleImageEditBox) {
			renderSpellTitleImageCandidate(guiGraphics, font, cx, cy, cw);
		}
		guiGraphics.pose().popPose();
	}

	private void renderSpellTitleImageCandidate(GuiGraphics g, Font font, int menuX, int menuY, int menuWidth) {
		var screen = Minecraft.getInstance().screen;
		if (screen == null) return;
		String selected = spellTitleImageEditBox.getValue().trim();
		if (stringCompletionHoverIndex >= 0 && stringCompletionHoverIndex < stringCompletionItems.size()) {
			var candidate = stringCompletionItems.get(stringCompletionHoverIndex);
			if (!candidate.folder()) selected = candidate.value();
		}
		ResourceLocation texture = ResourceLocation.tryParse(selected);
		int spaceRight = screen.width - menuX - menuWidth - 8;
		int spaceLeft = menuX - 8;
		int previewWidth = Math.min(160, Math.max(spaceLeft, spaceRight));
		if (previewWidth < 80 || screen.height < 80) return;
		int previewHeight = Math.min(136, screen.height - 8);
		int px = spaceRight >= previewWidth ? menuX + menuWidth + 4 : menuX - previewWidth - 4;
		int py = Math.max(4, Math.min(screen.height - previewHeight - 4, menuY));
		g.fill(px, py, px + previewWidth, py + previewHeight, 0xFF1A1A30);
		g.renderOutline(px, py, previewWidth, previewHeight, 0xFF666688);
		g.drawString(font, spellTitleLabel("image_preview"), px + 5, py + 5, 0xFFFFCC88, false);
		int imageX = px + 5, imageY = py + 18, imageWidth = previewWidth - 10, imageHeight = previewHeight - 36;
		for (int dy = 0; dy < imageHeight; dy += 8) {
			for (int dx = 0; dx < imageWidth; dx += 8) {
				int color = ((dx / 8 + dy / 8) & 1) == 0 ? 0xFF303747 : 0xFF424B5D;
				g.fill(imageX + dx, imageY + dy, imageX + Math.min(imageWidth, dx + 8), imageY + Math.min(imageHeight, dy + 8), color);
			}
		}
		boolean shown = texture != null && spellTitleImagePreview.renderImagePreview(g, texture, imageX, imageY, imageWidth, imageHeight);
		String status = shown ? selected : spellTitleLabel(selected.isBlank() ? "image_preview_empty" : "image_preview_missing");
		g.drawString(font, font.plainSubstrByWidth(status, previewWidth - 10), px + 5, py + previewHeight - 12,
				shown ? 0xFFBBC7D9 : 0xFFFFB487, false);
	}

	private Map<String, Integer> listTokenCounts(String text) {
		Map<String, Integer> ans = new HashMap<>();
		for (String token : splitList(text)) {
			String key = token.toLowerCase(java.util.Locale.ROOT);
			ans.put(key, ans.getOrDefault(key, 0) + 1);
		}
		return ans;
	}

	private String listCompletionDisplayName(String option) {
		if (!SpellEditorLocalization.isChinese()) {
			return option;
		}
		if (isBulletOption(option)) {
			return SpellEditorLocalization.danmakuBulletShapeName(option);
		}
		return SpellEditorLocalization.t(option.replace('_', ' '));
	}

	// --- Expression completion ---

	private void applyExprCompletion() {
		if (exprCompletionItems == null || exprCompletionTarget == null) return;
		if (exprCompletionHoverIndex < 0 || exprCompletionHoverIndex >= exprCompletionItems.size()) return;
		ExprCompletionItem item = exprCompletionItems.get(exprCompletionHoverIndex);
		if (item.folder()) {
			if (!EXPANDED_EXPR_COMPLETION_GROUPS.remove(item.groupKey())) {
				EXPANDED_EXPR_COMPLETION_GROUPS.add(item.groupKey());
			}
			rebuildExprCompletionItems();
			for (int i = 0; i < exprCompletionItems.size(); i++) {
				ExprCompletionItem rebuilt = exprCompletionItems.get(i);
				if (rebuilt.folder() && rebuilt.groupKey().equals(item.groupKey())) {
					exprCompletionHoverIndex = i;
					break;
				}
			}
			ensureExprCompletionHoverVisible();
			return;
		}
		String chosen = item.value();
		if (chosen == null) return;
		String template = getFuncInsertText(chosen);
		int cursorInTemplate = getFuncCursorInTemplate(chosen);
		String text = exprCompletionTarget.getValue();
		int cursor = exprCompletionTarget.getCursorPosition();
		String newText = text.substring(0, exprCompletionInsertStart) + template + text.substring(cursor);
		int newPos = exprCompletionInsertStart + cursorInTemplate;
		exprCompletionTarget.setValue(newText);
		exprCompletionTarget.setCursorPosition(newPos);
		try {
			// Clear selection so only cursor moves, not a range
			var method = net.minecraft.client.gui.components.EditBox.class.getDeclaredMethod("setHighlightPos", int.class);
			method.setAccessible(true);
			method.invoke(exprCompletionTarget, newPos);
		} catch (Exception ignored) {}
		closeExprCompletion();
	}

	private void closeExprCompletion() {
		exprCompletionItems = null;
		exprCompletionMatches = List.of();
		exprCompletionGrouped = false;
		exprCompletionHoverIndex = -1;
		exprCompletionTarget = null;
		exprCompletionScrollOffset = 0;
	}

	private void ensureExprCompletionHoverVisible() {
		if (exprCompletionItems == null || exprCompletionTarget == null) return;
		int visible = computeCompletionBounds(exprCompletionTarget, exprCompletionItems.size())[4];
		if (exprCompletionHoverIndex < exprCompletionScrollOffset) {
			exprCompletionScrollOffset = exprCompletionHoverIndex;
		} else if (exprCompletionHoverIndex >= exprCompletionScrollOffset + visible) {
			exprCompletionScrollOffset = exprCompletionHoverIndex - visible + 1;
		}
		int maxScroll = Math.max(0, exprCompletionItems.size() - visible);
		exprCompletionScrollOffset = Math.max(0, Math.min(maxScroll, exprCompletionScrollOffset));
	}

	private void doRenderExprCompletion(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		if (exprCompletionItems == null || exprCompletionTarget == null) return;
		Font font = Minecraft.getInstance().font;
		int itemCount = exprCompletionItems.size();
		int itemH = DROPDOWN_ITEM_H;
		int[] bounds = computeCompletionBounds(exprCompletionTarget, itemCount);
		int cx = bounds[0], cy = bounds[1], cw = bounds[2], totalH = bounds[3];
		int visibleItems = bounds[4];
		int maxScroll = Math.max(0, itemCount - visibleItems);
		exprCompletionScrollOffset = Math.max(0, Math.min(maxScroll, exprCompletionScrollOffset));
		int scrollbarW = itemCount > visibleItems ? 6 : 0;
		int contentW = cw - scrollbarW;

		guiGraphics.pose().pushPose();
		guiGraphics.pose().translate(0, 0, 200);
		guiGraphics.fill(cx + 2, cy + 2, cx + cw + 2, cy + totalH + 2, 0x88000000);
		guiGraphics.fill(cx, cy, cx + cw, cy + totalH, 0xFF1a1a30);
		guiGraphics.fill(cx, cy, cx + cw, cy + 1, 0xFF666688);
		guiGraphics.fill(cx, cy + totalH - 1, cx + cw, cy + totalH, 0xFF666688);
		guiGraphics.fill(cx, cy, cx + 1, cy + totalH, 0xFF666688);
		guiGraphics.fill(cx + cw - 1, cy, cx + cw, cy + totalH, 0xFF666688);

		if (mouseX >= cx && mouseX < cx + contentW && mouseY >= cy && mouseY < cy + totalH) {
			int rawIdx = (mouseY - cy) / itemH + exprCompletionScrollOffset;
			if (rawIdx >= 0 && rawIdx < itemCount) exprCompletionHoverIndex = rawIdx;
		}

		int visCount = Math.min(itemCount - exprCompletionScrollOffset, visibleItems);
		for (int i = 0; i < visCount; i++) {
			int itemIndex = i + exprCompletionScrollOffset;
			if (itemIndex >= itemCount) break;
			int iy = cy + i * itemH;
			if (iy + itemH > cy + totalH) break;
			ExprCompletionItem item = exprCompletionItems.get(itemIndex);
			boolean hovered = itemIndex == exprCompletionHoverIndex;
			if (hovered) guiGraphics.fill(cx + 1, iy, cx + contentW - 1, iy + itemH, 0x44FFFFFF);
			int textColor = item.folder()
					? (hovered ? 0xFFFFFFFF : 0xFFB0C4DE)
					: (hovered ? 0xFFFFDD66 : 0xFFDDDDDD);
			guiGraphics.drawString(font, item.label(), cx + 4 + item.depth() * 8, iy + 4,
					textColor, false);
		}
		if (itemCount > visibleItems) {
			int sbX = cx + cw - scrollbarW;
			guiGraphics.fill(sbX, cy, sbX + scrollbarW, cy + totalH, 0x33FFFFFF);
			int trackH = totalH - 2;
			int thumbH = Math.max(10, trackH * visibleItems / itemCount);
			int thumbTravel = trackH - thumbH;
			if (thumbTravel > 0) {
				int thumbY = cy + 1 + thumbTravel * exprCompletionScrollOffset / Math.max(1, maxScroll);
				guiGraphics.fill(sbX + 1, thumbY, sbX + scrollbarW - 1, thumbY + thumbH, 0xAAAAAACC);
			}
		}
		guiGraphics.pose().popPose();
	}

	public boolean hasExprCompletion() {
		return exprCompletionItems != null;
	}

	public boolean isEditingExprBox() {
		for (var eb : exprEditBoxes) {
			if (eb.isFocused()) return true;
		}
		return false;
	}

}
