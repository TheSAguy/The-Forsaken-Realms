package forge.adventure.scene;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.SnapshotArray;
import com.badlogic.gdx.utils.TimeUtils;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.AdventureQuestData;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.Current;
import forge.adventure.util.EconomyBuildings;
import forge.adventure.util.TownRestoration;
import forge.adventure.data.AdventureQuestStage;
import forge.adventure.stage.PointOfInterestMapSprite;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.KeyBinding;
import forge.adventure.util.NavArrowActor;
import forge.adventure.world.World;
import forge.adventure.world.WorldSave;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Displays the rewards of a fight or a treasure
 */
public class MapViewScene extends UIScene {
    private static MapViewScene object;
    private final ScrollPane scroll;
    private final Image img;
    private Texture miniMapTexture; // this plane's own minimap texture - see refreshMap()
    private final Image miniMapPlayer;
    private final Group table;
    private final List<TypingLabel> labels;
    private int index = -1;
    private float avatarX = 0, avatarY = 0;
    private Set<Vector2> positions;
    private final List<TypingLabel> details;
    /** WORLD position each entry of {@code details} is anchored to, index-aligned with it - so a zoom
     *  step can lay the labels out again from scratch instead of nudging them (round 162). */
    private final List<float[]> detailAnchors = Lists.newArrayList();
    /** Round 573: overlay labels that say whose they are ("Arena: 1 day") - never mistaken for a neighbour's number, so
     *  placeDetail() does not hide them for sitting nearer another place. They still never overlap anything. */
    private final java.util.Set<TypingLabel> selfNamedDetails = new java.util.HashSet<>();
    /** Round 292: the quest and bookmark labels ("pins") and their WORLD anchors, index-aligned - laid out
     *  from the anchor at every zoom step by layoutPins(), exactly like the overlay labels. */
    private final List<TypingLabel> pins = Lists.newArrayList();
    private final List<float[]> pinAnchors = Lists.newArrayList();
    /** Round 292: index-aligned with pins - true for a bookmark star, which sits as a badge ABOVE its place so the
     *  place's own number keeps the centre (see layoutPins()); quest labels sit on the place. */
    private final List<Boolean> pinAbove = Lists.newArrayList();
    /** Round 292: the centre of every place drawn on the map (active and explored), rebuilt on enter() - what a
     *  shifted label is measured against in closerToAnotherPlace(). */
    private final List<float[]> places = Lists.newArrayList();
    /** Round 292: the height of one line of overlay text, measured once - see detailLineHeight(). */
    private float detailLineHeight = -1f;
    /** Round 292: the WORLD position of each entry of mageMarkers (mage, guard and legend dots), index-aligned. */
    private final List<float[]> markerAnchors = Lists.newArrayList();
    private final float maxZoom = 1.2f;
    // Round 152 (user request: "Is it possible to have the over-world map zoom out further?").
    // 0.25 -> 0.12 is about seven more 0.9x steps, roughly halving the smallest scale again.
    private final float minZoom = 0.12f;
    private Set<PointOfInterest> bookmark;
    private int lastOverlayMode = 0; // 0=none, 1=details, 2=events, 3=reputation
    // Territory Control (MOD_SCOPE.md #7): one colored dot per in-flight capture mage, same
    // palette as the corner minimap's own dots (GameHUD.getMageMarkerColor()) - requested
    // directly: "I see the mages on the small mini-map... but I don't see them on the
    // mini-map when I look at the Zoom view." Rebuilt on every enter() from live WorldStage
    // state - this whole scene is a static snapshot (the player marker is positioned once on
    // enter the same way), so no per-frame tracking is needed here.
    private final List<Image> mageMarkers = Lists.newArrayList();
    /** Round 768: the town specialty badges among mageMarkers - shown only in the Names view, see showBadges(). */
    private final List<Image> badgeMarkers = Lists.newArrayList();
    // Round 162 (user: "the attack lines do not refresh / remove when you click through the
    // different views"; review S5/S6). The Attacks view's lines used to be dropped into
    // mageMarkers at UNZOOMED map coordinates, and no other view knew they were there: they
    // survived every later view, and after a zoom step sat off the map. They now live in their
    // own lists, every view clears them, and layoutAttacks() places them through the same
    // scale-and-offset the labels use, re-laying them on every zoom step. Endpoints are kept as
    // WORLD coordinates so a re-layout is a pure function of the current zoom.
    private final List<float[]> attackEnds = Lists.newArrayList();
    private final List<Color> attackColors = Lists.newArrayList();
    private final List<Image> attackLines = Lists.newArrayList();
    /** The homeward guard line: the guard dot's LIME, dimmed. */
    private static final Color GUARD_HOMEWARD = new Color(0.55f, 0.8f, 0.45f, 1f);
    private final List<TypingLabel> bookmarkLabels = Lists.newArrayList();
    private static final Color INK = new Color(0.18f, 0.12f, 0.07f, 1);
    private static final Color RULE = new Color(0.55f, 0.42f, 0.28f, 1);
    private static final Color NOTE_FADED = Color.valueOf("a8977d");
    private static BitmapFont noteFont;
    private static final String BOUNCE = "{JUMP=0.2}";
    private TypingLabel destinationMarker;
    private Table tooltip;
    private PointOfInterest tooltipPoi;
    private boolean tooltipPinned;
    private TextArea noteField;
    private static final float NOTE_WIDTH = 180;
    private static final float INSET_SIZE = 44;
    private final IntSet swallowKeyUp = new IntSet();
    private static final int SEARCH_RESULTS = 5;
    // Height of a row of map buttons plus a margin
    private static final float BUTTON_CLEARANCE = 28;
    private static final Color PARCHMENT = Color.valueOf("e4d2aa");
    private final NavArrowActor playerArrow = new NavArrowActor();
    private final TextField searchField = Controls.newTextField("");
    private final Table searchBox = new Table();
    private final Table searchResults = new Table();
    private final Drawable searchShade = Controls.getSkin().newDrawable("white-pixel", new Color(0, 0, 0, 0.12f));
    private final Drawable insetFrame = Controls.getSkin().newDrawable("pressedMap", new Color(0.85f, 0.85f, 0.85f, 1));
    private final TextraLabel searchTagLabel = Controls.newTextraLabel("");
    private final Container<Container<TextraLabel>> searchTag = new Container<>(new Container<>(searchTagLabel));
    private final List<PointOfInterest> searchMatches = Lists.newArrayList();
    private final List<TypingLabel> searchLabels = Lists.newArrayList();
    private int searchIndex;
    private float searchReturnX, searchReturnY;

    public static MapViewScene instance() {
        if (object == null)
            object = new MapViewScene();
        return object;
    }

    private MapViewScene() {
        super(Forge.isLandscapeMode() ? "ui/map.json" : "ui/map_portrait.json");
        ui.onButtonPress("done", this::done);
        ui.onButtonPress("quest", this::scroll);
        //TODO:Add Translations for buttons
        ui.onButtonPress("details", this::details);
        ui.onButtonPress("events", this::events);
        ui.onButtonPress("reputation", this::reputation);
        ui.onButtonPress("names", this::names);
        ui.onButtonPress("attacks", this::attacks); // round 156
        ui.onButtonPress("history", HistoryScene::show); // round 626: the History replay (this plane's map.json only)
        ui.onButtonPress("zoomIn", this::zoomIn);
        ui.onButtonPress("zoomOut", this::zoomOut);
        ui.onButtonPress("search", this::openSearch);
        scroll = new ScrollPane(null,Controls.getSkin()) {
            @Override
            public void addScrollListener() {
                return;
            }
        };
        scroll.setName("map");
        scroll.setActor(Controls.newTextraLabel(""));
        scroll.setWidth(ui.findActor("map").getWidth());
        scroll.setHeight(ui.findActor("map").getHeight());
        ui.addActor(scroll);
        scroll.setZIndex(1);
        playerArrow.setTouchable(Touchable.disabled);
        ui.addActor(playerArrow);
        buildSearch();
        labels = Lists.newArrayList();
        positions = Sets.newHashSet();
        bookmark = Sets.newHashSet();
        table = new Group();
        scroll.setActor(table);
        img = new Image();
        miniMapPlayer = new Image() {
            @Override
            public void draw(Batch batch, float parentAlpha) {
                drawPlayerRing(batch, parentAlpha, this); // round 251: the pulsing gold ring, under the avatar
                super.draw(batch, parentAlpha);
            }
        };
        img.setPosition(0, 0);
        table.addActor(img);
        table.addActor(miniMapPlayer);
        miniMapPlayer.setZIndex(2);
        details = Lists.newArrayList();
        ui.addListener(new InputListener() {
            public boolean scrolled(InputEvent event, float x, float y, float scrollAmountX, float scrollAmountY) {
                event.cancel();
                scroll.setScrollbarsVisible(true);
                if (scrollAmountY > 0) {
                    zoomOut();
                    return true;
                } else if (scrollAmountY < 0) {
                    zoomIn();
                    return true;
                }
                return false;
            }
        });
        stage.setScrollFocus(ui);
        table.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                closeSearch(false);
                PointOfInterest poi = poiAt(x, y);
                if (poi == null)
                    hideTooltip();
                else
                    showTooltip(poi, true);
            }

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y) {
                if (tooltipPinned)
                    return false;
                PointOfInterest poi = poiAt(x, y);
                if (poi != tooltipPoi) {
                    hideTooltip();
                    if (poi != null)
                        showTooltip(poi, false);
                }
                if (tooltip != null)
                    placeTooltip(event.getStageX(), event.getStageY());
                return false;
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                super.exit(event, x, y, pointer, toActor);
                if (pointer == -1 && !tooltipPinned && (toActor == null || !toActor.isDescendantOf(table)))
                    hideTooltip();
            }
        });
    }

    private float poiMapX(PointOfInterest poi) {
        return img.getScaleX() * getMapX(poi.getPosition().x) + img.getX();
    }

    private float poiMapY(PointOfInterest poi) {
        return img.getScaleY() * getMapY(poi.getPosition().y) + img.getY();
    }

    private PointOfInterest poiAt(float x, float y) {
        PointOfInterest nearest = null;
        float nearestDist = 8 * 8;
        World world = WorldSave.getCurrentSave().getWorld();
        for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
            if (!poi.getActive())
                continue;
            // Engine merge 12.09: a tooltip only for a place whose centre tile is explored, round 292's rule for what the
            // map shows (rebuildPlaces): a hover must not find a place under the fog of war.
            Vector2 c = poi.getCenter();
            if (!world.isExploredWorld((int) (c.x / world.getTileSize()), (int) (c.y / world.getTileSize())))
                continue;
            float dist = Vector2.dst2(x, y, poiMapX(poi), poiMapY(poi));
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = poi;
            }
        }
        return nearest;
    }

    private void showTooltip(PointOfInterest poi, boolean pinned) {
        hideTooltip();
        PointOfInterestChanges changes = pinned ? WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID())
                : peekChanges(poi);
        tooltipPoi = poi;
        tooltipPinned = pinned;
        tooltip = new Table();
        tooltip.setBackground(Controls.getSkin().get("paper", ScrollPane.ScrollPaneStyle.class).background);
        tooltip.pad(7, 8, 6, 8).left();
        tooltip.setTouchable(pinned ? Touchable.enabled : Touchable.disabled);
        String title = changes.isVisited() ? poi.getDisplayName() : "[/]" + Forge.getLocalizer().getMessage("lblMapUnexplored");
        TextraLabel titleLabel = Controls.newTextraLabel("[BLACK]" + title);
        Container<?> inset;
        Table text = new Table();
        text.add(titleLabel).left();
        if (changes.isVisited()) {
            Sprite sprite = poi.getSprite();
            float largest = Math.max(sprite.getRegionWidth(), sprite.getRegionHeight());
            // whole-number scales keep the pixel art even
            float scale = largest <= 16 ? 2 : largest > INSET_SIZE - 8 ? 0.5f : 1;
            inset = new Container<>(new Image(sprite)).size(sprite.getRegionWidth() * scale, sprite.getRegionHeight() * scale);
            String type = typeLabel(poi);
            if (type != null) {
                text.row();
                text.add(Controls.newTextraLabel("[%80]" + QuestLogScene.INK_SOFT + type)).left();
            }
        } else {
            inset = new Container<>(Controls.newTextraLabel("[%200]" + QuestLogScene.INK_SOFT + "?"));
        }
        TextraLabel progress = null;
        // Engine merge 12.09: the cleared and floor lines only where the plane shows cleared marks (clearedMarksShown)
        boolean showCleared = clearedMarksShown();
        if (showCleared && WorldSave.getCurrentSave().isPointOfInterestCleared(poi.getID())) {
            progress = Controls.newTextraLabel("[%80][+Cleared] " + QuestLogScene.INK_SOFT + Forge.getLocalizer().getMessage("lblMapCleared"));
        } else if (showCleared && changes.getFloorCount() > 1 && changes.getClearedFloorCount() < changes.getFloorCount()) {
            progress = Controls.newTextraLabel("[%80]" + QuestLogScene.INK_SOFT + Forge.getLocalizer().getMessage("lblMapFloorsCleared",
                    changes.getClearedFloorCount(), changes.getFloorCount()));
        }
        if (progress != null) {
            text.row();
            text.add(progress).left().padTop(1);
        }
        inset.setBackground(insetFrame);
        Table heading = new Table();
        heading.add(inset).size(INSET_SIZE);
        heading.add(text).padLeft(6);
        tooltip.add(heading).left();
        TextraLabel star = null;
        if (pinned || changes.isBookmarked()) {
            star = Controls.newTextraLabel(changes.isBookmarked() ? "[+Star]" : "[#7a7a7a][+Star]");
            star.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    setBookmarked(poi, changes, !changes.isBookmarked());
                    showTooltip(poi, true);
                }
            });
            star.pack();
        }
        boolean isTarget = poi == WorldStage.getInstance().getNavigationPOI();
        TextraLabel track = null;
        if (pinned || isTarget) {
            track = Controls.newTextraLabel(isTarget ? "[+GPS]" : "[#7a7a7a][+GPS]");
            track.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    AdventureQuestController.trackQuest(isTarget ? null : questFor(poi));
                    Current.player().setNavigationTarget(isTarget ? null : poi);
                    drawQuestMarkers();
                    showTooltip(poi, true);
                }
            });
            track.pack();
        }
        TextraLabel starLabel = star, trackLabel = track;
        float minWidth = 8 + INSET_SIZE + 6 + text.getPrefWidth() + 8 + (star == null ? 0 : star.getWidth() + 2) + (track == null ? 0 : track.getWidth() + 2) + 8;
        if (pinned) {
            noteField = newNoteField(changes, () -> layoutTooltip(minWidth, starLabel, trackLabel));
            tooltip.row();
            // libgdx hides a field's message text while it has focus, and this field takes focus on open
            TextraLabel placeholder = Controls.newTextraLabel("[/][#" + NOTE_FADED + "]" + Forge.getLocalizer().getMessage("lblMapAddNote"));
            placeholder.setTouchable(Touchable.disabled);
            placeholder.setVisible(changes.getNote().isEmpty());
            noteField.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    placeholder.setVisible(noteField.getText().isEmpty());
                }
            });
            tooltip.add(new Stack(noteField, new Container<>(placeholder).top().left().padLeft(1))).width(NOTE_WIDTH).left().padTop(3);
        } else if (!changes.getNote().isEmpty()) {
            TextraLabel noteLabel = Controls.newTextraLabel("[BLACK]" + changes.getNote().replace("[", "[["));
            tooltip.row();
            Cell<?> noteCell = tooltip.add(noteLabel).left().padTop(3);
            if (noteLabel.getPrefWidth() > NOTE_WIDTH) {
                noteLabel.setWrap(true);
                noteLabel.setWidth(NOTE_WIDTH);
                noteLabel.layout();
                noteCell.width(NOTE_WIDTH).height(noteLabel.getPrefHeight());
            }
        }
        addQuests(poi, pinned);

        layoutTooltip(minWidth, star, track);

        ui.addActor(tooltip);
        if (pinned) {
            Vector2 anchor = table.localToStageCoordinates(new Vector2(poiMapX(poi), poiMapY(poi)));
            placeTooltip(anchor.x, anchor.y);
            stage.setKeyboardFocus(noteField);
            noteField.setCursorPosition(noteField.getText().length());
        }
    }

    private static String typeLabel(PointOfInterest poi) {
        String type = poi.getData().type;
        if (type == null)
            return null;
        String key = switch (type) {
            case "town" -> "lblMapTown";
            case "capital" -> "lblMapCapital";
            case "castle" -> "lblMapCastle";
            case "cave" -> "lblMapCave";
            case "dungeon" -> "lblMapDungeon";
            case "sidebosseasy" -> "lblMapSideBossEasy";
            case "sidebossmoderate" -> "lblMapSideBossModerate";
            case "sidebosshard" -> "lblMapSideBossHard";
            default -> null;
        };
        return key == null ? null : Forge.getLocalizer().getMessage(key);
    }

    private void layoutTooltip(float minWidth, TextraLabel star, TextraLabel track) {
        sizeToCells(tooltip, minWidth);
        // The icons straddle the top edge, just inside the right corner
        float right = tooltip.getWidth() - 10;
        for (TextraLabel icon : new TextraLabel[] {star, track}) {
            if (icon == null)
                continue;
            tooltip.addActor(icon);
            right -= icon.getWidth();
            icon.setPosition(right, tooltip.getHeight() - icon.getHeight() * 0.8f);
            right -= 2;
        }
    }

    // Sizes a pad(7, 8, 6, 8) paper table from its cells, because the paper background's 48px minimum would inflate getPrefHeight
    private static void sizeToCells(Table paper, float minWidth) {
        float contentWidth = 0, contentHeight = 0;
        for (Cell<?> cell : paper.getCells()) {
            contentWidth = Math.max(contentWidth, cell.getPrefWidth() + cell.getPadLeft());
            contentHeight += cell.getPrefHeight() + cell.getPadTop();
        }
        paper.setSize(Math.max(8 + contentWidth + 8, minWidth), 7 + contentHeight + 6);
        paper.invalidate();
        paper.layout();
    }

    private void addQuests(PointOfInterest poi, boolean pinned) {
        boolean first = true;
        for (AdventureQuestData quest : Current.player().getQuests()) {
            List<AdventureQuestStage> stages = Lists.newArrayList();
            for (AdventureQuestStage stage : quest.getActiveStages()) {
                if (stage.getTargetPOI() != null && stage.getTargetPOI().getID().equals(poi.getID()))
                    stages.add(stage);
            }
            if (stages.isEmpty())
                continue;
            if (first) {
                // When a POI is selected, the note's ruled line already separates the quests, so skip the divider
                if (!pinned) {
                    tooltip.row();
                    tooltip.add(new Image(Controls.getSkin().newDrawable("white-pixel", RULE))).height(1).expandX().fillX().padTop(7);
                }
                tooltip.row();
                tooltip.add(Controls.newTextraLabel("[%90]" + QuestLogScene.INK_SOFT + Forge.getLocalizer().getMessage("lblQuests"))).left().padTop(pinned ? 7 : 4);
            }
            tooltip.row();
            TextraLabel name = Controls.newTextraLabel(QuestLogScene.TRACKED + quest.getName());
            if (pinned) {
                name.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        clearMap();
                        Forge.switchScene(QuestLogScene.instance(MapViewScene.this).showQuest(quest));
                    }
                });
            }
            tooltip.add(name).left().padTop(first ? 1 : 5);
            for (AdventureQuestStage stage : stages) {
                tooltip.row();
                tooltip.add(Controls.newTextraLabel("[%80]" + QuestLogScene.INK + "☐ " + stage.name)).left().padTop(1).padLeft(4);
            }
            first = false;
        }
    }

    private void hideTooltip() {
        if (tooltip != null)
            tooltip.remove();
        if (noteField != null && stage.getKeyboardFocus() == noteField)
            stage.setKeyboardFocus(null);
        tooltip = null;
        tooltipPoi = null;
        tooltipPinned = false;
        noteField = null;
    }

    // Places the tooltip up and right of the point, or on the other side where it would leave the map
    private void placeTooltip(float x, float y) {
        Vector2 min = scroll.localToStageCoordinates(new Vector2(0, 0));
        float px = x + 10, py = y + 10;
        if (px + tooltip.getWidth() > min.x + scroll.getWidth())
            px = x - 10 - tooltip.getWidth();
        if (py + tooltip.getHeight() + 8 > min.y + scroll.getHeight())
            py = y - 10 - tooltip.getHeight();
        px = Math.min(px, min.x + scroll.getWidth() - tooltip.getWidth());
        py = Math.min(py, min.y + scroll.getHeight() - tooltip.getHeight());
        tooltip.setPosition(Math.max(min.x, px), Math.max(min.y, py));
    }

    private TextArea newNoteField(PointOfInterestChanges changes, Runnable onRowsChanged) {
        TextField.TextFieldStyle style = new TextField.TextFieldStyle(Controls.getSkin().get(TextField.TextFieldStyle.class));
        style.font = getNoteFont();
        style.fontColor = INK;
        style.focusedFontColor = INK;
        style.cursor = Controls.getSkin().newDrawable("white-pixel", INK);
        style.cursor.setMinWidth(1);
        TextureRegion pixel = Controls.getSkin().getRegion("white-pixel");
        float lineHeight = style.font.getLineHeight();
        BaseDrawable ruledLine = new BaseDrawable() {
            @Override
            public void draw(Batch batch, float x, float y, float width, float height) {
                Color old = batch.getColor().cpy();
                batch.setColor(NOTE_FADED);
                for (float lineY = y + height - getTopHeight() - lineHeight; lineY >= y; lineY -= lineHeight)
                    batch.draw(pixel, x, lineY + 1, width, 1);
                batch.setColor(old);
            }
        };
        ruledLine.setLeftWidth(1);
        ruledLine.setRightWidth(1);
        ruledLine.setTopHeight(1);
        ruledLine.setBottomHeight(3);
        style.background = ruledLine;
        style.focusedBackground = ruledLine;
        TextArea field = new TextArea(changes.getNote(), style);
        field.setMaxLength(200);
        field.setPrefRows(noteRows(changes.getNote()));
        field.addListener(new ChangeListener() {
            int rows = noteRows(changes.getNote());

            @Override
            public void changed(ChangeEvent event, Actor actor) {
                changes.setNote(field.getText());
                int newRows = noteRows(field.getText());
                if (newRows != rows) {
                    rows = newRows;
                    field.setPrefRows(rows);
                    // setPrefRows does not invalidate, and the Stack around the field caches its height
                    field.invalidateHierarchy();
                    onRowsChanged.run();
                }
            }
        });
        return field;
    }

    // Measured slightly narrower than the TextArea, so its new row exists before the text wraps into it
    private static int noteRows(String text) {
        BitmapFont font = getNoteFont();
        GlyphLayout layout = new GlyphLayout(font, text, Color.WHITE, NOTE_WIDTH - 8, Align.left, true);
        return Math.max(1, Math.round((layout.height - font.getCapHeight()) / font.getLineHeight()) + 1);
    }

    // A private copy of the skin font, because Controls.getBitmapFont changes the shared font's scale
    private static BitmapFont getNoteFont() {
        if (noteFont == null) {
            BitmapFont skinFont = Controls.getSkin().getFont("default");
            noteFont = new BitmapFont(skinFont.getData().fontFile, skinFont.getRegion(), skinFont.getData().flipped);
            noteFont.setUseIntegerPositions(false);
        }
        return noteFont;
    }

    private void setBookmarked(PointOfInterest poi, PointOfInterestChanges changes, boolean val) {
        changes.setIsBookmarked(val);
        PointOfInterestMapSprite sprite = WorldStage.getInstance().getMapSprite(poi);
        if (sprite != null)
            sprite.setBookmarked(val, poi);
        else if (val)
            addBookmark(poi);
        else
            removeBookmark(poi);
        drawBookmarks();
    }

    private void drawBookmarks() {
        drawPins();
    }

    private void drawQuestMarkers() {
        drawPins();
    }

    /**
     * Engine merge 12.09: upstream's quest markers (#13253: one per active stage's place, the arrow's target bouncing, a
     * marker for a place picked on the map that no quest names), its bookmark stars and its cleared marks (#13240) are
     * built as round 292's pins, so zooming lays them out again with every other label, and a tooltip's Track or star
     * rebuilds them all. Bookmarks go first: the star sits on its place and a quest label there makes room. A cleared
     * mark shows only on a plane whose items atlas has the Cleared picture (not TFR's today).
     */
    private void drawPins() {
        for (TypingLabel pin : pins)
            pin.remove();
        if (destinationMarker != null)
            destinationMarker.remove();
        destinationMarker = null;
        pins.clear();
        pinAnchors.clear();
        pinAbove.clear();
        labels.clear();
        positions.clear();
        bookmarkLabels.clear();
        PointOfInterest arrowTarget = WorldStage.getInstance().getNavigationPOI();
        for (AdventureQuestData adq : Current.player().getQuests()) {
            for (AdventureQuestStage stage : adq.getActiveStages()) {
                PointOfInterest poi = stage.getTargetPOI();
                if (poi == null || positions.contains(poi.getCenter()))
                    continue; //don't map duplicate position to prevent stacking
                boolean isTarget = arrowTarget != null && poi.getID().equals(arrowTarget.getID());
                labels.add(addPin(poi, (isTarget ? BOUNCE + "[+GPS]{ENDJUMP}" : "[+GPS]") + "[%?BLACKEN] " + adq.name, false));
                positions.add(poi.getCenter());
            }
        }
        // Kept out of labels, which the quest button cycles through
        if (arrowTarget != null && !positions.contains(arrowTarget.getCenter()))
            destinationMarker = addPin(arrowTarget, BOUNCE + "[+GPS]", false);
        if (clearedMarksShown()) {
            for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
                if (WorldSave.getCurrentSave().isPointOfInterestCleared(poi.getID()))
                    addPin(poi, "[%75][+Cleared]", true);
            }
        }
        for (PointOfInterest poi : bookmark)
            bookmarkLabels.add(addPin(poi, "[%75][+Star] ", true));
        index = -1;
        TextraButton questButton = ui.findActor("quest");
        if (questButton != null) {
            questButton.setDisabled(labels.isEmpty());
            questButton.setVisible(!labels.isEmpty());
        }
        layoutPins();
    }

    /** A badge sits above its place (pinAbove) and goes to the front of the pins, which layoutPins() places in order. */
    private TypingLabel addPin(PointOfInterest poi, String text, boolean badge) {
        TypingLabel label = Controls.newTypingLabel(text);
        table.addActor(label);
        // Round 292: sized BEFORE it is placed (a TypingLabel reads 0x0 until pack() - see placeDetailLabel()), then
        // placed from its world anchor by layoutPins().
        label.pack();
        label.skipToTheEnd();
        int at = badge ? 0 : pins.size();
        pins.add(at, label);
        pinAnchors.add(at, new float[]{poi.getCenter().x, poi.getCenter().y});
        pinAbove.add(at, badge);
        return label;
    }

    /** Engine merge 12.09: upstream #13240's cleared marks need the Cleared picture in the plane's items atlas. */
    private static boolean clearedMarksShown() {
        return Config.instance().getItemSprite("Cleared") != null;
    }

    /** Engine merge 12.09: TFR's peekPointOfInterestChanges returns null for a place with no saved changes. */
    private static PointOfInterestChanges peekChanges(PointOfInterest poi) {
        PointOfInterestChanges changes = WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
        return changes != null ? changes : new PointOfInterestChanges();
    }

    private static AdventureQuestData questFor(PointOfInterest poi) {
        AdventureQuestData found = null;
        for (AdventureQuestData adq : Current.player().getQuests()) {
            if (adq.getActiveStages().stream().anyMatch(stage -> stage.hasValidPOI(poi)) && (found == null || adq.isTracked))
                found = adq;
        }
        return found;
    }

    private TypingLabel addMarker(PointOfInterest poi, String text) {
        TypingLabel label = Controls.newTypingLabel(text);
        table.addActor(label);
        label.setPosition(poiMapX(poi) - label.getWidth() / 2, poiMapY(poi) - label.getHeight() / 2);
        label.skipToTheEnd();
        positions.add(poi.getPosition());
        return label;
    }

    private void buildSearch() {
        searchField.setFocusTraversal(false);
        TextField.TextFieldStyle style = new TextField.TextFieldStyle(searchField.getStyle());
        searchBox.setBackground(style.background);
        style.background = null;
        style.focusedBackground = null;
        style.fontColor = Color.WHITE;
        style.focusedFontColor = Color.WHITE;
        searchField.setStyle(style);
        searchField.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                updateSearchResults();
            }
        });
        searchBox.setTouchable(Touchable.enabled);
        searchBox.add(Controls.newTextraLabel("[%60][+Magnifier]")).padLeft(3);
        searchBox.add(searchField).growX().padLeft(2);
        searchResults.setTouchable(Touchable.enabled);
        searchResults.setBackground(Controls.getSkin().get("paper", ScrollPane.ScrollPaneStyle.class).background);
        searchResults.pad(7, 8, 6, 8);
        searchTag.getActor().setBackground(Controls.getSkin().newDrawable("white-pixel", PARCHMENT));
        searchTag.getActor().pad(0, 3, 0, 3);
        searchTag.setBackground(Controls.getSkin().newDrawable("white-pixel", Color.BLACK));
        searchTag.pad(1);
        searchTag.setTouchable(Touchable.disabled);
    }

    private boolean isSearching() {
        return searchBox.hasParent();
    }

    private boolean isTypingSearch() {
        return isSearching() && stage.getKeyboardFocus() == searchField;
    }

    private void openSearch() {
        hideTooltip();
        Actor button = ui.findActor("search");
        button.setVisible(false);
        float width = Math.min(160, scroll.getWidth() - 60);
        searchBox.setBounds(button.getX() + (button.getWidth() - width) / 2, button.getY(), width, button.getHeight());
        ui.addActor(searchBox);
        searchReturnX = scroll.getScrollX();
        searchReturnY = scroll.getScrollY();
        searchField.setCursorPosition(searchField.getText().length());
        updateSearchResults();
        if (Controllers.getCurrent() != null) {
            requestTextInput(searchField.getText(), text -> {
                searchField.setText(text);
                updateSearchResults();
                stage.setKeyboardFocus(searchField);
            });
        } else {
            // Next frame, because Android delivers the typed character of the key that opened the search after its release
            Gdx.app.postRunnable(() -> {
                if (isSearching())
                    stage.setKeyboardFocus(searchField);
            });
            Gdx.input.setOnscreenKeyboardVisible(true);
        }
    }

    private void closeSearch(boolean restoreView) {
        if (!isSearching())
            return;
        searchBox.remove();
        searchResults.remove();
        clearSearchLabels();
        if (stage.getKeyboardFocus() == searchField)
            stage.setKeyboardFocus(null);
        Gdx.input.setOnscreenKeyboardVisible(false);
        ui.findActor("search").setVisible(true);
        if (restoreView) {
            scroll.setScrollX(searchReturnX);
            scroll.setScrollY(searchReturnY);
        }
    }

    private void pickSearchResult(PointOfInterest poi) {
        closeSearch(false);
        showTooltip(poi, true);
    }

    private void updateSearchResults() {
        String query = searchField.getText().trim();
        searchMatches.clear();
        if (!query.isEmpty()) {
            for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
                PointOfInterestChanges changes = peekChanges(poi);
                if (poi.getActive() && changes.isVisited() && (indexOfIgnoreCase(poi.getDisplayName(), query) >= 0
                        || indexOfIgnoreCase(changes.getNote(), query) >= 0))
                    searchMatches.add(poi);
            }
            Vector2 player = WorldStage.getInstance().getPlayerSprite().getCenter();
            searchMatches.sort(Comparator.comparingDouble(poi -> poi.getPosition().dst2(player)));
            if (searchMatches.size() > SEARCH_RESULTS)
                searchMatches.subList(SEARCH_RESULTS, searchMatches.size()).clear();
        }
        searchResults.clearChildren();
        clearSearchLabels();
        if (searchMatches.isEmpty()) {
            searchResults.remove();
            return;
        }
        for (PointOfInterest poi : searchMatches) {
            Table row = new Table();
            row.setTouchable(Touchable.enabled);
            row.add(Controls.newTextraLabel("[BLACK]" + highlight(poi.getDisplayName(), query, "[BLACK]"))).left().expandX();
            String note = peekChanges(poi).getNote().replace('\n', ' ');
            if (indexOfIgnoreCase(note, query) >= 0) {
                row.row();
                row.add(Controls.newTextraLabel("[%80][/]" + QuestLogScene.INK_SOFT + highlight(excerpt(note, query), query, QuestLogScene.INK_SOFT))).left();
            }
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    pickSearchResult(poi);
                }
            });
            searchResults.add(row).growX().row();
            TypingLabel label = Controls.newTypingLabel("[%?BLACKEN]" + poi.getDisplayName().replace("[", "[["));
            label.skipToTheEnd();
            label.setTouchable(Touchable.disabled);
            table.addActor(label);
            searchLabels.add(label);
        }
        sizeToCells(searchResults, searchBox.getWidth());
        searchResults.setPosition(searchBox.getX() + (searchBox.getWidth() - searchResults.getWidth()) / 2, searchBox.getY() - 2 - searchResults.getHeight());
        ui.addActor(searchResults);
        table.addActor(searchTag);
        selectSearchResult(0);
    }

    private void selectSearchResult(int selected) {
        searchIndex = selected;
        for (int i = 0; i < searchMatches.size(); i++) {
            ((Table) searchResults.getCells().get(i).getActor()).setBackground(i == selected ? searchShade : null);
            searchLabels.get(i).setVisible(i != selected);
        }
        PointOfInterest poi = searchMatches.get(selected);
        searchTagLabel.setText("[BLACK]" + poi.getDisplayName().replace("[", "[["));
        searchTag.pack();
        // Centres the place in the free space between the results and the bottom buttons
        float freeTop = searchResults.getY() - scroll.localToStageCoordinates(new Vector2(0, 0)).y;
        float offset = scroll.getHeight() / 2 - (BUTTON_CLEARANCE + freeTop) / 2;
        scroll.scrollTo(poiMapX(poi), poiMapY(poi) + offset, 0, 0, true, true);
    }

    private void placeSearchLabels() {
        for (int i = 0; i < searchLabels.size(); i++) {
            TypingLabel label = searchLabels.get(i);
            PointOfInterest poi = searchMatches.get(i);
            label.setPosition(poiMapX(poi) - label.getWidth() / 2, poiMapY(poi) - label.getHeight() / 2);
            if (i == searchIndex)
                searchTag.setPosition(poiMapX(poi) - searchTag.getWidth() / 2, poiMapY(poi) + 6);
        }
    }

    private void clearSearchLabels() {
        for (TypingLabel label : searchLabels)
            label.remove();
        searchLabels.clear();
        searchTag.remove();
    }

    // Matches char by char, because toLowerCase can change a string's length and shift every index after it
    private static int indexOfIgnoreCase(String text, String query) {
        for (int i = 0; i + query.length() <= text.length(); i++) {
            if (text.regionMatches(true, i, query, 0, query.length()))
                return i;
        }
        return -1;
    }

    // Wraps the first match in the match colour, then returns to base
    private static String highlight(String text, String query, String base) {
        int at = indexOfIgnoreCase(text, query);
        if (at < 0)
            return text.replace("[", "[[");
        return text.substring(0, at).replace("[", "[[") + QuestLogScene.TRACKED + text.substring(at, at + query.length()).replace("[", "[[")
                + base + text.substring(at + query.length()).replace("[", "[[");
    }

    // A window of the note around the match, so a long note keeps the result list narrow
    private static String excerpt(String note, String query) {
        final int length = 36;
        if (note.length() <= length)
            return note;
        int at = indexOfIgnoreCase(note, query);
        int start = Math.max(0, Math.min(at - 12, note.length() - length));
        int end = Math.min(note.length(), start + length);
        return (start > 0 ? "…" : "") + note.substring(start, end) + (end < note.length() ? "…" : "");
    }

    private void placePlayerArrow() {
        Vector2 player = miniMapPlayer.localToStageCoordinates(new Vector2(miniMapPlayer.getWidth() / 2, miniMapPlayer.getHeight() / 2));
        Vector2 origin = scroll.localToStageCoordinates(new Vector2(0, 0));
        float w = scroll.getWidth(), h = scroll.getHeight();
        if (player.x >= origin.x && player.x <= origin.x + w && player.y >= origin.y && player.y <= origin.y + h) {
            playerArrow.setVisible(false);
            return;
        }
        // The chevron is drawn 24 units out from the actor's position
        float halfW = w / 2 - 10 - 24, halfH = h / 2 - BUTTON_CLEARANCE - 24;
        float cx = origin.x + w / 2, cy = origin.y + h / 2;
        Vector2 direction = new Vector2(player.x - cx, player.y - cy);
        float t = Math.min(halfW / Math.abs(direction.x), halfH / Math.abs(direction.y));
        playerArrow.setPosition(cx + direction.x * t, cy + direction.y * t);
        playerArrow.navTargetAngle = direction.angleDeg();
        playerArrow.setVisible(true);
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (tooltipPinned) {
            Vector2 anchor = table.localToStageCoordinates(new Vector2(poiMapX(tooltipPoi), poiMapY(tooltipPoi)));
            placeTooltip(anchor.x, anchor.y);
        }
        placeSearchLabels();
        placePlayerArrow();
    }

    @Override
    public boolean keyPressed(int keycode) {
        // Map buttons fire on key release, so swallow the release of any key pressed while a POI is selected or a search is open
        if (tooltipPinned || isTypingSearch())
            swallowKeyUp.add(keycode);
        if (isTypingSearch()) {
            if (KeyBinding.Back.isPressed(keycode))
                closeSearch(true);
            // W and S type into the field
            else if (!searchMatches.isEmpty() && KeyBinding.Up.isPressed(keycode, keycode != Input.Keys.W))
                selectSearchResult((searchIndex + searchMatches.size() - 1) % searchMatches.size());
            else if (!searchMatches.isEmpty() && KeyBinding.Down.isPressed(keycode, keycode != Input.Keys.S))
                selectSearchResult((searchIndex + 1) % searchMatches.size());
            return true;
        }
        if (tooltipPinned && KeyBinding.Back.isPressed(keycode)) {
            hideTooltip();
            return true;
        }
        // While typing a note, Enter starts a new line and letters must not trigger the map's key bindings
        if (noteField != null && stage.getKeyboardFocus() == noteField)
            return true;
        if (tooltipPinned && KeyBinding.Use.isPressed(keycode)) {
            hideTooltip();
            return true;
        }
        return super.keyPressed(keycode);
    }

    @Override
    public boolean keyReleased(int keycode) {
        if (swallowKeyUp.remove(keycode)) {
            // Picks next frame, because Android delivers Enter's typed character after its release, and the pick focuses the note field
            if (isTypingSearch() && KeyBinding.Use.isPressed(keycode) && !searchMatches.isEmpty()) {
                PointOfInterest poi = searchMatches.get(searchIndex);
                Gdx.app.postRunnable(() -> {
                    if (isSearching())
                        pickSearchResult(poi);
                });
            }
            return true;
        }
        return super.keyReleased(keycode);
    }


    /**
     * Round 251 (the user picked "A - a gold ring that pulses" from a preview): the player's avatar reads like a
     * building icon on this map - round 247's reported "town" was the player's own marker - so it is drawn inside a
     * gold ring (ui/player_ring.png, pixel art), with a fainter copy that grows to 1.35x and fades every 1.2 s. Called
     * from miniMapPlayer's own draw(), so every zoom and scroll adjustment made to the marker applies to the ring too;
     * the rectangle is the one Image.draw() fills (scaled about the origin). No ring on a plane without the file.
     */
    private static void drawPlayerRing(Batch batch, float parentAlpha, Image marker) {
        Texture ring = Forge.getAssets().getTexture(Config.instance().getFile("ui/player_ring.png"), true, false);
        float w = marker.getWidth() * marker.getScaleX();
        float h = marker.getHeight() * marker.getScaleY();
        if (ring == null || w <= 0 || h <= 0)
            return;
        float cx = marker.getX() + marker.getOriginX() * (1f - marker.getScaleX()) + w / 2f;
        float cy = marker.getY() + marker.getOriginY() * (1f - marker.getScaleY()) + h / 2f;
        float size = Math.max(w, h) * 1.45f;
        float t = (TimeUtils.millis() % 1200L) / 1200f;
        float halo = size * (1f + 0.35f * t);
        float packed = batch.getPackedColor();
        batch.setColor(1f, 1f, 1f, 0.55f * (1f - t) * parentAlpha);
        batch.draw(ring, cx - halo / 2f, cy - halo / 2f, halo, halo);
        batch.setColor(1f, 1f, 1f, parentAlpha);
        batch.draw(ring, cx - size / 2f, cy - size / 2f, size, size);
        batch.setPackedColor(packed);
    }

    public boolean done() {
        clearMap();
        Forge.switchToLast();
        return true;
    }

    private void clearMap() {
        closeSearch(false);
        hideTooltip();
        swallowKeyUp.clear();
        GameHUD.getInstance().getTouchpad().setVisible(false);
        SnapshotArray<Actor> allActors = table.getChildren();
        for (int i = 0; i < allActors.size; i++) {
            if (allActors.get(i) instanceof TypingLabel) {
                allActors.get(i).remove();
                i--;
            }
        }
        labels.clear();
        positions.clear();
        details.clear();
        detailAnchors.clear();
        pins.clear(); // round 292
        pinAnchors.clear();
        pinAbove.clear();
        places.clear();
        // The TypingLabel sweep above doesn't catch the mage marker Images - remove them
        // explicitly (they're rebuilt from live state on every enter() anyway).
        for (Image marker : mageMarkers)
            marker.remove();
        mageMarkers.clear();
        markerAnchors.clear(); // round 292
        badgeMarkers.clear(); // round 768
        clearAttacks();
        bookmarkLabels.clear();
        miniMapPlayer.setScale(1);
        img.setScale(1);
        img.setPosition(0,0);
        // Round 934 (Fable P3-55, Android memory): the 2800x2800 map texture (about 31 MB) is freed on leaving, a frame
        // later so nothing draws it freed; enter() uploads it again (refreshMap()).
        com.badlogic.gdx.Gdx.app.postRunnable(() -> {
            if (Forge.getCurrentScene() != this && miniMapTexture != null) {
                img.setDrawable(null);
                miniMapTexture.dispose();
                miniMapTexture = null;
            }
        });
        index = -1;
    }

    /** Round 865: where the next enter() centers the map, once (world px) - null for the player, as always. */
    private com.badlogic.gdx.math.Vector2 focus;

    public void focusOn(com.badlogic.gdx.math.Vector2 worldPos) {
        focus = worldPos == null ? null : worldPos.cpy();
    }

    public void addBookmark(PointOfInterest point) {
        if (point == null)
            return;
        bookmark.add(point);
    }

    public void removeBookmark(PointOfInterest point) {
        if (point == null)
            return;
        bookmark.remove(point);
    }

    public boolean scroll() {
        if (!labels.isEmpty()) {
            index++;
            if (index >= labels.size()) {
                index = -1;
                scroll.scrollTo(avatarX, avatarY, miniMapPlayer.getWidth(), miniMapPlayer.getHeight(), true, true);
                return true;
            }
            TypingLabel label = labels.get(index);
            scroll.scrollTo(label.getX(), label.getY(), miniMapPlayer.getWidth(), miniMapPlayer.getHeight(), true, true);
        }
        return true;
    }

    private void setOverlayButtonStates(int mode) {
        String[] buttons = {"details", "events", "reputation", "names", "attacks"};
        // Each mode shows only the *next* button in the cycle
        // mode 0 (none/names): show "details"
        // mode 1 (details):    show "events"
        // mode 2 (events):     show "reputation"
        // mode 3 (reputation): show "names"
        int activeIndex = mode; // the button to show (wraps: 0->details, 1->events, 2->reputation, 3->names)
        for (int i = 0; i < buttons.length; i++) {
            TextraButton btn = ui.findActor(buttons[i]);
            if (btn != null) {
                btn.setVisible(i == activeIndex);
                btn.setDisabled(i != activeIndex);
            }
        }
    }

    public void details() {
        lastOverlayMode = 1;
        setOverlayButtonStates(1);
        showBadges(false);
        // Self-cleanup (2026-08-16 review finding) - the other 3 overlay builders (events()/
        // reputation()/names()) all clear their own previously-added labels before rebuilding;
        // this one never did, so a double enter()/details() call (without an intervening leave())
        // would silently stack a second full set of labels on top of the first. Matches the
        // sibling pattern exactly.
        clearDetails();
        clearAttacks();
        List<PointOfInterest> allPois = activePointsOfInterest();
        // GLOBAL label collision avoidance (2026-08-15, replaces the earlier per-POI-only offset
        // map - user screenshot near the Capitol showed labels from three DIFFERENT nearby POIs
        // garbled into each other, which per-POI stacking is architecturally incapable of
        // preventing): every placed label records its rectangle; a new label that would intersect
        // any already-placed one shifts DOWN one label height at a time until clear. Seeded with
        // the quest/bookmark TypingLabels enter() already placed directly on the table, so
        // detail labels dodge those too. Same-POI stacking (name + event + under-attack) falls
        // out of the same rule with no special casing.
        List<Rectangle> placedLabelRects = Lists.newArrayList();
        for (Actor existing : table.getChildren()) {
            if (existing instanceof TypingLabel)
                placedLabelRects.add(new Rectangle(existing.getX(), existing.getY(), existing.getWidth(), existing.getHeight()));
        }
        // Round 156 (user: "On the mini-map, guard info screen, remove the Set information. It
        // should not be on that screen."). The event/set-block labels used to be drawn here, from
        // a 2026-08-17 request made before this overlay also carried Under Attack and garrison
        // labels. With all three competing for the same POI positions the set names were the ones
        // crowding out the information the player opens this view for, so they are gone.

        // Towns under attack (2026-08-14 user request: "Details or Events could show towns under
        // attack" - the minimap buttons audit found neither actually did). One label per in-
        // flight Territory Control capture mage with a live target, drawn at the TARGET town's
        // position (the mage's own current position already has its own dot via the marker loop
        // in enter()) - colored the same as that mage's minimap dot for a consistent read. Safe
        // on every plane, not just this one: getTerritoryMages() simply returns empty where
        // Territory Control isn't active.
        // Round 183 (code review S10): ONE "Under Attack!" per town, with the attacker count - a label per mage
        // stacked at the same town used up the shift budget, so the garrison label placed after them was the
        // one dropped, on exactly the town that most needed it.
        java.util.Map<String, Integer> attackersPerTown = new java.util.HashMap<>();
        for (EnemySprite mage : WorldStage.getInstance().getTerritoryMages())
            if (mage.territoryTarget != null)
                attackersPerTown.merge(mage.territoryTarget.getID(), 1, Integer::sum);
        java.util.Set<String> labelledTowns = new java.util.HashSet<>();
        for (EnemySprite mage : WorldStage.getInstance().getTerritoryMages()) {
            PointOfInterest targetPoi = mage.territoryTarget;
            if (targetPoi == null || !labelledTowns.add(targetPoi.getID()))
                continue;
            // Fog-of-war gate (2026-08-15 adversarial review finding) - same check the mage-dot
            // marker loop in enter() already applies to the mage's OWN position; without it this
            // label leaked an unexplored town's existence/location/under-attack status through
            // solid fog, since it draws at the TARGET's position rather than the mage's.
            int targetTileX = (int) (targetPoi.getCenter().x / WorldSave.getCurrentSave().getWorld().getTileSize());
            int targetTileY = (int) (targetPoi.getCenter().y / WorldSave.getCurrentSave().getWorld().getTileSize());
            if (!WorldSave.getCurrentSave().getWorld().isCurrentlyVisible(targetTileX, targetTileY))
                continue;
            int attackers = attackersPerTown.getOrDefault(targetPoi.getID(), 1);
            TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] Under Attack!" + (attackers > 1 ? " x" + attackers : ""));
            label.setColor(GameHUD.getMageMarkerColor(mage.territoryColor));
            placeDetailLabel(label, targetPoi.getCenter().x, targetPoi.getCenter().y, placedLabelRects);
        }
        // Round 484: towns being pillaged (TownPillage) - the player has entered or owns each, so no fog gate is needed.
        for (Object[] pillaged : forge.adventure.util.TownPillage.mapLabels()) {
            PointOfInterest town = (PointOfInterest) pillaged[0];
            TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] " + pillaged[1]);
            label.setColor(Color.ORANGE);
            placeDetailLabel(label, town.getCenter().x, town.getCenter().y, placedLabelRects);
        }

        // Garrison strength (round 147, user request). Added to THIS overlay rather than a new one
        // because Details is already where "Under Attack!" lives, and the two answer the same
        // question together: which of my towns is threatened, and what is standing in that town.
        // Same fog-of-war gate as above - a garrison label would otherwise leak an unexplored
        // town's existence.
        for (PointOfInterest poi : allPois) {
            forge.adventure.pointofintrest.PointOfInterestChanges changes =
                    WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
            if (changes == null || !forge.adventure.util.TownRestoration.isTownRestored(changes))
                continue;
            int tileX = (int) (poi.getCenter().x / WorldSave.getCurrentSave().getWorld().getTileSize());
            int tileY = (int) (poi.getCenter().y / WorldSave.getCurrentSave().getWorld().getTileSize());
            if (!WorldSave.getCurrentSave().getWorld().isCurrentlyVisible(tileX, tileY))
                continue;
            StringBuilder garrison = new StringBuilder();
            for (int i = 0; i < changes.getGuardCount(); i++) {
                if (garrison.length() > 0)
                    garrison.append(", ");
                garrison.append(forge.adventure.util.EconomyBuildings.guardTierDisplayName(changes.getGuardTier(i)));
            }
            // A roaming guard on its way here (or already standing at the gate) counts as part of
            // this town's defence for the purposes of "what is protecting this place".
            for (forge.adventure.data.RoamingGuardData roamer : forge.adventure.util.RoamingGuards.roster()) {
                if (roamer.returningHome || !poi.getID().equals(roamer.missionPoiId))
                    continue;
                if (garrison.length() > 0)
                    garrison.append(", ");
                garrison.append("Roaming ").append(forge.adventure.util.RoamingGuards.displayName(roamer.tier));
            }
            if (garrison.length() == 0)
                continue;
            TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] Guards: " + garrison);
            placeDetailLabel(label, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
        }
    }

    /** Places one Details-overlay label centered at the given WORLD position (converted through
     *  the current img scale/offset, same math the old inline placement used), shifting it DOWN
     *  one label height at a time while its rectangle would intersect any already-placed label's,
     *  then records the final rectangle. libGDX is y-up, so "down" = subtract - the same
     *  direction the old per-POI eventLabelYOffset already shifted. */
    /** How far a label may be nudged to dodge its neighbours before it is dropped instead - see
     *  the note in placeDetailLabel(). Four label-heights is far enough to unstack a small cluster
     *  and short enough that the label is still plainly attached to its own POI. */
    private static final int MAX_LABEL_SHIFTS = 4;

    private static boolean overlapsAny(Rectangle rect, List<Rectangle> placed) {
        for (Rectangle other : placed)
            if (rect.overlaps(other))
                return true;
        return false;
    }

    /**
     * Every POI this map view should draw anything for.
     * <p>
     * Round 200, from a player bug report: "I have died in the cave, which then disappeared from
     * the game, but the minimap still showed Cave text." A rotated-out dungeon or cave is NOT
     * removed from {@code getAllPointOfInterest()} - DungeonRotation.hidePoi() only calls
     * {@code setActive(false)} - and {@code World.redrawAllPoiMarkers()} honours that flag, which is
     * why the ICON vanished. All four of this scene's own label loops iterated the raw list with no
     * such check, so the name, its reputation number and the rest kept being drawn over empty
     * ground.
     * <p>
     * Filtering here rather than at each call site because the defect was identical in all four and
     * the next view added would have inherited it too. It also covers the RESERVE pool, which is
     * deactivated the same way (DungeonRotation seeds it with setActive(false)) and is likewise not
     * on the map.
     */
    private List<PointOfInterest> activePointsOfInterest() {
        List<PointOfInterest> out = Lists.newArrayList();
        for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
            if (poi != null && poi.getActive())
                out.add(poi);
        }
        return out;
    }

    private void placeDetailLabel(TypingLabel label, float worldX, float worldY, List<Rectangle> placedLabelRects) {
        table.addActor(label);
        details.add(label);
        detailAnchors.add(new float[]{worldX, worldY});
        // Root cause of labels rendering fused/overlapping (user report, 4th time raised)
        // 2026-08-17: TypingLabel/TextraLabel (textratypist 0.8.2) never call setSize()/pack()
        // internally, so immediately after addActor() getWidth()/getHeight() both read 0 - every
        // collision rectangle below is 0x0, Rectangle.overlaps() can never return true, and the
        // "shift down until clear" loop never fires no matter how many labels share a position.
        // pack() sizes the label from its own preferred size without touching position.
        label.pack();
        label.skipToTheEnd();
        // Round 292: placed by placeDetail(), the SAME code every zoom step runs, against the pins and the labels
        // already placed - so a view built while zoomed out lands exactly where the next zoom step would put it.
        // `placedLabelRects` is no longer consulted: every caller filled it from the labels on the map, which is
        // what placedPins() plus the loop below read directly. A label that finds no room is now HIDDEN, not
        // removed, so it comes back when the map is zoomed in (round 158's "better absent than misplaced" holds).
        List<Placed> placed = placedPins();
        for (int i = 0; i < details.size() - 1 && i < detailAnchors.size(); i++) {
            TypingLabel other = details.get(i);
            if (other.isVisible())
                placed.add(new Placed(new Rectangle(other.getX(), other.getY(), other.getWidth(), other.getHeight()),
                        detailAnchors.get(i)));
        }
        placeDetail(details.size() - 1, placed);
    }

    /** Round 292: one label placed on the map, with the place it belongs to. */
    private static final class Placed {
        final Rectangle rect;
        final float[] anchor;

        Placed(Rectangle rect, float[] anchor) {
            this.rect = rect;
            this.anchor = anchor;
        }
    }

    /** Round 292: the pins as they stand now, for the overlay labels to step around. */
    private List<Placed> placedPins() {
        List<Placed> placed = Lists.newArrayList();
        for (int i = 0; i < pins.size() && i < pinAnchors.size(); i++) {
            TypingLabel pin = pins.get(i);
            if (pin.isVisible())
                placed.add(new Placed(new Rectangle(pin.getX(), pin.getY(), pin.getWidth(), pin.getHeight()),
                        pinAnchors.get(i)));
        }
        return placed;
    }

    /**
     * Places overlay label {@code i} at the current zoom and returns whether it is shown. Centred on its place,
     * then shifted down one line at a time past anything in the way - round 158's bounded rule, every position
     * up to MAX_LABEL_SHIFTS tested (round 183 S10; layoutDetails()'s own copy of the loop never tested the last
     * one, so it hid labels that would have fit).
     * <p>
     * Round 292, the second half of the user's report: a shift is a fixed distance ON SCREEN, so the further out
     * the map is zoomed, the further a shifted label sits from its own place on the MAP - and on a zoomed-out
     * map one line down is the next town, which is exactly how a reputation number came to read as some other
     * town's. So a label pushed aside by ANOTHER place's label is hidden when it would sit closer to another
     * place than to its own; it comes back as the map is zoomed in. A label stacked under its own place's other
     * labels (a capital's arena lines under its number) is exempt - it hangs from its own stack.
     */
    private boolean placeDetail(int i, List<Placed> placed) {
        TypingLabel label = details.get(i);
        float[] anchor = detailAnchors.get(i);
        float ax = img.getScaleX() * getMapX(anchor[0]) + img.getX();
        float ay = img.getScaleY() * getMapY(anchor[1]) + img.getY();
        boolean selfNamed = selfNamedDetails.contains(label); // round 573
        // Round 573 (the user: "My arena is not showing up on the mini-map"): in a dense cluster - the player's Capitol
        // ringed by its towns - the line below runs into a neighbour's label and was hidden at every zoom out. Below
        // is tried first, as before; ABOVE as well, by the same rules, and the nearer clear spot wins (below on a tie).
        Rectangle below = shiftedClear(label, anchor, ax, ay, placed, false, selfNamed);
        Rectangle above = shiftedClear(label, anchor, ax, ay, placed, true, selfNamed);
        Rectangle rect = below == null ? above
                : above == null || Math.abs(below.y - (ay - label.getHeight() / 2)) <= Math.abs(above.y - (ay - label.getHeight() / 2)) ? below : above;
        boolean show = rect != null;
        label.setVisible(show);
        if (show) {
            label.setPosition(rect.x, rect.y);
            placed.add(new Placed(rect, anchor));
        }
        return show;
    }

    /** Round 292's placement in one direction (round 573: {@code up} or down): centred on the place, then shifted a
     *  line at a time past anything in the way - the spot, or null when none is clear or it would read as another
     *  place's label (a self-naming label is exempt from that last test). */
    private Rectangle shiftedClear(TypingLabel label, float[] anchor, float ax, float ay, List<Placed> placed,
                                   boolean up, boolean selfNamed) {
        Rectangle rect = new Rectangle(ax - label.getWidth() / 2, ay - label.getHeight() / 2,
                label.getWidth(), label.getHeight());
        int shifts = 0;
        boolean pushedByAnotherPlace = false;
        Placed hit = firstOverlap(rect, placed);
        while (hit != null && shifts < MAX_LABEL_SHIFTS) {
            if (!samePlace(hit.anchor, anchor))
                pushedByAnotherPlace = true;
            rect.y += up ? label.getHeight() : -label.getHeight();
            shifts++;
            hit = firstOverlap(rect, placed);
        }
        if (hit != null || (pushedByAnotherPlace && !selfNamed && closerToAnotherPlace(rect, anchor, ax, ay, up)))
            return null;
        return rect;
    }

    private static Placed firstOverlap(Rectangle rect, List<Placed> placed) {
        for (Placed p : placed) {
            if (rect.overlaps(p.rect))
                return p;
        }
        return null;
    }

    private static boolean samePlace(float[] a, float[] b) {
        return Math.abs(a[0] - b[0]) < 0.5f && Math.abs(a[1] - b[1]) < 0.5f;
    }

    /** Round 292: would a reader take this shifted label for another place's? Measured from the label's TOP edge,
     *  the edge it hangs from, against every place drawn on the map. Round 573: a label placed ABOVE its place hangs
     *  from its BOTTOM edge ({@code above}). */
    private boolean closerToAnotherPlace(Rectangle rect, float[] anchor, float ax, float ay, boolean above) {
        float px = rect.x + rect.width / 2, py = above ? rect.y : rect.y + rect.height;
        float own = Vector2.dst2(px, py, ax, ay);
        for (float[] place : places) {
            if (samePlace(place, anchor))
                continue;
            float ox = img.getScaleX() * getMapX(place[0]) + img.getX();
            float oy = img.getScaleY() * getMapY(place[1]) + img.getY();
            if (Vector2.dst2(px, py, ox, oy) < own)
                return true;
        }
        return false;
    }

    /** Round 292: the places a reader can see on the map - active, with an explored centre tile. */
    private void rebuildPlaces() {
        places.clear();
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        for (PointOfInterest poi : activePointsOfInterest()) {
            Vector2 c = poi.getCenter();
            if (world.isExploredWorld((int) (c.x / world.getTileSize()), (int) (c.y / world.getTileSize())))
                places.add(new float[]{c.x, c.y});
        }
    }

    /** Round 292: the height of one line of overlay text - where a bookmark badge's bottom edge goes so it clears
     *  the number centred on the same place. Measured once from a sample label, not guessed. */
    private float detailLineHeight() {
        if (detailLineHeight <= 0f) {
            TypingLabel probe = Controls.newTypingLabel("[%?BLACKEN] 0");
            probe.pack();
            detailLineHeight = probe.getHeight();
        }
        return detailLineHeight;
    }

    public void events() {
        lastOverlayMode = 2;
        setOverlayButtonStates(2);
        showBadges(false);
        clearDetails();
        clearAttacks();
        // Routed through placeDetailLabel()'s collision avoidance (2026-08-17) - previously
        // placed directly with no overlap protection at all, unlike details()/names().
        List<Rectangle> placedLabelRects = Lists.newArrayList();
        for (Actor existing : table.getChildren()) {
            if (existing instanceof TypingLabel)
                placedLabelRects.add(new Rectangle(existing.getX(), existing.getY(), existing.getWidth(), existing.getHeight()));
        }
        List<PointOfInterest> allPois = activePointsOfInterest();
        for (PointOfInterest poi : allPois) {
            int rep = WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID()).getMapReputation();
            if (rep != 0) {
                TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] " + rep);
                placeDetailLabel(label, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
            }
        }
        addArenaCountdowns(allPois, placedLabelRects);
        addInnTournaments(allPois, placedLabelRects);
    }

    /**
     * Round 594 (the user: "Would be nice to see what inn tournaments are going on in one of the views. Maybe the
     * 'Details' view?"): one line at each town whose Inn holds a tournament for the player - in this view, beside the
     * Arena countdowns, rather than Details, which round 156 cleared of the Inns' set names so its Under Attack, Pillaged
     * and Guards labels stay readable. What the Inn would show: this week's tournament (format and set), or how far the
     * player is in one. A tournament dealt in an earlier week that the Inn will replace on the next visit (round 368), a
     * finished or abandoned one, and a town not visited are left out; Inns not visited have no tournament yet.
     */
    private void addInnTournaments(List<PointOfInterest> pois, List<Rectangle> placedLabelRects) {
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        if (world == null || Current.player() == null)
            return;
        int week = forge.adventure.util.SpawnTierWeighting.currentWeek(world);
        java.util.Map<String, PointOfInterest> byId = new java.util.HashMap<>();
        for (PointOfInterest poi : pois)
            byId.put(poi.getID(), poi);
        StringBuilder logLine = new StringBuilder();
        for (forge.adventure.data.AdventureEventData e : Current.player().getEvents()) {
            PointOfInterest poi = e.sourceID == null ? null : byId.get(e.sourceID);
            if (poi == null || !WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID()).isVisited())
                continue;
            String state;
            switch (e.eventStatus) {
                case Available:
                    if (week > 0 && e.createdWeek != week)
                        continue; // the Inn deals this week's on the next visit
                    state = e.cardBlockName == null ? "" : " - " + e.cardBlockName;
                    break;
                case Entered:
                case Ready:
                    state = " - [GREEN]entered";
                    break;
                case Started:
                    state = " - [GREEN]round " + Math.max(1, e.currentRound);
                    break;
                case Completed:
                    state = " - [GREEN]prizes waiting";
                    break;
                default:
                    continue; // Awarded / Abandoned: over
            }
            String format = e.format == null ? "Tournament" : e.format.name();
            TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] Inn: " + format + state);
            selfNamedDetails.add(label); // like the Arena lines, it names its own venue
            placeDetailLabel(label, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
            logLine.append(' ').append(poi.getDisplayName()).append('=').append(format).append('/').append(e.eventStatus)
                    .append(e.cardBlockName == null ? "" : "/" + e.cardBlockName).append(';');
        }
        if (logLine.length() > 0)
            System.out.println("[TFR-MapView] reputation view: Inn tournaments (week " + week + ") -" + logLine);
    }

    /**
     * Round 226 (user: "On the Reputation view on the Mini-map, can we add to that how many days till you
     * can compete in the next Arena match. So show the player's capitol and 5 AI capitol").
     * <p>
     * NOTE ON NAMES: this plane's ui/map.json labels the button with id "events" as "Reputation", so the
     * view the player calls Reputation is events() - the one that draws the reputation numbers. (The
     * button with id "reputation" is labelled "Landmarks".) The ids are upstream's and are offset from
     * what each view shows here.
     * <p>
     * One line per venue, stacked under the town's reputation number by placeDetailLabel()'s collision
     * avoidance: "ready" when the player may enter, otherwise the days until the weekly allowance
     * returns - the very test and key the arena itself uses (ArenaScene.weeklyLockDaysLeft).
     * <ul>
     * <li>The five AI capitals each have one venue. Shown only once VISITED, the rule the Names view
     *     follows: a line on an unfound capital would mark its position through the fog.</li>
     * <li>The Player Capitol has one venue at Level 1 and two at Level 2 (Normal and Challenging lock
     *     separately). The map cannot see the arena's building level - that is keyed by a map object id
     *     only the arena screen knows - so ArenaScene notes "in use" and "Level 2" on the town's own
     *     mapFlags, and a win already in the ledger counts as proof for saves that predate the flags.
     *     A Capitol whose arena the player has never opened shows nothing.</li>
     * </ul>
     * Gated on arenaUpgradesEnabled like the rest of the arena economy, so stock planes are untouched.
     */
    private void addArenaCountdowns(List<PointOfInterest> pois, List<Rectangle> placedLabelRects) {
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        if (world == null || !Config.instance().getConfigData().arenaUpgradesEnabled)
            return;
        StringBuilder logLine = new StringBuilder();
        for (PointOfInterest poi : pois) {
            if (poi.getData() == null)
                continue;
            boolean playerCapitol = TownRestoration.CAPITOL_POI_NAME.equals(poi.getData().name);
            boolean aiCapital = !playerCapitol && forge.adventure.util.TerritoryControl.isAiCapital(poi.getData());
            if (!playerCapitol && !aiCapital)
                continue;
            PointOfInterestChanges changes = WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID());
            if (!changes.isVisited())
                continue;
            if (aiCapital) {
                placeArenaLine(poi, "Arena", ArenaScene.weeklyLockDaysLeft(world, poi.getID(), false),
                        placedLabelRects, logLine);
                continue;
            }
            boolean wonNormal = world.getArenaWinWeek().containsKey(ArenaScene.weeklyArenaKeyFor(poi.getID(), false));
            boolean wonChallenging = world.getArenaWinWeek().containsKey(ArenaScene.weeklyArenaKeyFor(poi.getID(), true));
            boolean inUse = changes.getMapFlags().get(ArenaScene.ARENA_SEEN_FLAG) != null || wonNormal || wonChallenging;
            if (!inUse)
                continue;
            boolean levelTwo = changes.getMapFlags().get(ArenaScene.ARENA_LEVEL2_FLAG) != null || wonChallenging;
            placeArenaLine(poi, levelTwo ? "Normal Arena" : "Arena",
                    ArenaScene.weeklyLockDaysLeft(world, poi.getID(), false), placedLabelRects, logLine);
            if (levelTwo)
                placeArenaLine(poi, "Challenging Arena",
                        ArenaScene.weeklyLockDaysLeft(world, poi.getID(), true), placedLabelRects, logLine);
        }
        if (logLine.length() > 0)
            System.out.println("[TFR-MapView] reputation view: arena countdowns (day " + world.getCurrentDay()
                    + ", week " + world.getCurrentWeek() + ") -" + logLine);
    }

    /** Round 226: one "Arena: ready" / "Arena: 3 days" line at a capital - see addArenaCountdowns(). */
    private void placeArenaLine(PointOfInterest poi, String venue, int daysLeft,
                                List<Rectangle> placedLabelRects, StringBuilder logLine) {
        String when = daysLeft <= 0 ? "[GREEN]ready" : "[RED]" + daysLeft + (daysLeft == 1 ? " day" : " days");
        TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] " + venue + ": " + when);
        selfNamedDetails.add(label); // round 573: it names itself - see placeDetail()
        placeDetailLabel(label, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
        logLine.append(' ').append(poi.getDisplayName()).append(' ').append(venue).append('=')
                .append(daysLeft <= 0 ? "ready" : daysLeft + "d").append(';');
    }

    public void reputation() {
        lastOverlayMode = 3;
        setOverlayButtonStates(3);
        showBadges(false);
        clearDetails();
        clearAttacks();
        // Routed through placeDetailLabel()'s collision avoidance (2026-08-17) - same reasoning
        // as events() above.
        List<Rectangle> placedLabelRects = Lists.newArrayList();
        for (Actor existing : table.getChildren()) {
            if (existing instanceof TypingLabel)
                placedLabelRects.add(new Rectangle(existing.getX(), existing.getY(), existing.getWidth(), existing.getHeight()));
        }
        List<PointOfInterest> allPois = activePointsOfInterest();
        for (PointOfInterest poi : allPois) {
            if (WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID()).isVisited()) {
                if (poi.getData().isDungeon() || "castle".equalsIgnoreCase(poi.getData().type)) {
                    TypingLabel label = Controls.newTypingLabel("[%?BLACKEN] " + poi.getDisplayName());
                    placeDetailLabel(label, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
                }
            }
        }
    }

    public void names() {
        // Round 158: names() used to close the cycle back to Details, so the "attacks" button added
        // in round 156 was never made visible and the overlay could not be opened at all (its own
        // log line never appeared once in the user's session). Names now hands off to Attacks, and
        // attacks() closes the cycle.
        // Round 164 (Android/plane pass): a plane whose map layout has no "attacks" button (the stock
        // common/ui/map.json) used to dead-end here - the next button in the cycle did not exist, so
        // the only way back to Details was to leave the map. Close the cycle at Names on such planes.
        boolean hasAttacks = ui.findActor("attacks") != null;
        lastOverlayMode = hasAttacks ? 4 : 0;
        setOverlayButtonStates(hasAttacks ? 4 : 0);
        clearDetails();
        clearAttacks();
        showBadges(true); // round 768: the town specialty badges belong to this view

        // Town/capital names (moved here from details() - user request 2026-08-17: "Town names
        // need to be moved to the Names view and details should show the set info"). Visited-only,
        // same reasoning details() always used this text under: you learn a town's name by going
        // there, and it keeps hundreds of wilderness POIs from smothering the map.
        List<Rectangle> placedLabelRects = Lists.newArrayList();
        for (Actor existing : table.getChildren()) {
            if (existing instanceof TypingLabel)
                placedLabelRects.add(new Rectangle(existing.getX(), existing.getY(), existing.getWidth(), existing.getHeight()));
        }
        List<PointOfInterest> allPois = activePointsOfInterest();
        int portalTowns = 0;
        for (PointOfInterest poi : allPois) {
            String poiType = poi.getData().type;
            if (!"town".equalsIgnoreCase(poiType) && !"capital".equalsIgnoreCase(poiType))
                continue;
            PointOfInterestChanges changes = WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID());
            if (!changes.isVisited())
                continue;
            // Round 223 (user: "On the mini-map, the view that shows the town names. Can we add a
            // teleport symbol for player towns that have a portal?"). A [+Portal] glyph ahead of the
            // name of a player holding - a restored town, or the Capitol - that has a Teleporter
            // built. Same inline-glyph mechanism as the [+tfr] medallion (round 178), except the
            // image is registered in code from the teleporter building's own portal art, so there
            // is no new asset. Ownership is tested as well as the building: a town an AI captured
            // may keep its economyBuildingObjectIds (review S2-4 is still open), and a portal the
            // player cannot walk into is not worth marking.
            boolean portal = (TownRestoration.isTownRestored(changes)
                        || TownRestoration.CAPITOL_POI_NAME.equals(poi.getData().name))
                    && changes.hasEconomyBuildingOfType(EconomyBuildings.TELEPORTER);
            if (portal) {
                ensurePortalGlyph();
                portalTowns++;
            }
            TypingLabel nameLabel = Controls.newTypingLabel("[%?BLACKEN] "
                    + (portal ? PORTAL_GLYPH + " " : "") + poi.getDisplayName());
            placeDetailLabel(nameLabel, poi.getCenter().x, poi.getCenter().y, placedLabelRects);
        }
        if (portalTowns > 0)
            System.out.println("[TFR-MapView] names view: " + portalTowns
                    + " player town(s) carry the portal glyph");
    }

    /**
     * Round 768 (the user: "Let's move the town type to a view, vs always on, Probably the same view that shows the
     * teleporter icon"): the specialty badges are built hidden on every enter() - their corners still worked out once
     * by badgeAnchors() - and only the Names view shows them; every other view, and none, hides them again.
     */
    private void showBadges(boolean on) {
        for (Image badge : badgeMarkers)
            badge.setVisible(on);
        if (on && !badgeMarkers.isEmpty())
            System.out.println("[TFR-Specialty] Names view: " + badgeMarkers.size() + " town badge(s) shown");
    }

    /** Round 223: the markup name of the inline portal glyph - see {@link #ensurePortalGlyph()}. */
    private static final String PORTAL_GLYPH_NAME = "Portal";
    private static final String PORTAL_GLYPH = "[+" + PORTAL_GLYPH_NAME + "]";

    /**
     * Round 223: make {@code [+Portal]} resolvable on the shared Textra font.
     * <p>
     * Idempotent, and it checks the font's own name lookup rather than a static flag: Assets caches
     * the font, but if it is ever rebuilt the glyph is re-registered instead of the markup being drawn
     * as literal text. The image is the first frame of the teleporter building's "Active" shimmer
     * (EconomyBuildings, portal4.atlas) - the picture the player already knows as their portal. Names
     * are case-insensitive in the lookup; "Portal" is not a region of either atlas the font is built
     * from (the plane's items.atlas and pixelmana.atlas), so nothing is shadowed.
     * <p>
     * ROUND 225 (hotfix, user screenshots of the v1.11 Names view: "I see a ton of teleporters and the
     * icons seem big"): round 223 called {@code Font.addImage("Portal", region)}, and TextraTypist's
     * addImage maps the image onto the LAST CHARACTER of its first argument - the disassembly reads
     * {@code mapping.put(character.charAt(character.length() - 1), ...)} - and registers no name. So
     * every lowercase 'l' drawn by the shared font became the portal picture ("B▮ack Tower",
     * "F▮ooded Cave") for the rest of the session, and {@code [+Portal]} itself, unknown, printed as a
     * bare "+". The name-to-glyph route the item glyphs use is {@code addAtlas()}: it hands each region
     * its own private-use code point (from U+E000) and registers {@code nameLookup}/{@code
     * namesByCharCode}. A one-region atlas built from the same frame goes through exactly that path.
     */
    private static void ensurePortalGlyph() {
        com.github.tommyettinger.textra.Font font = Controls.getTextraFont();
        if (font == null || font.nameLookup.containsKey(PORTAL_GLYPH_NAME))
            return;
        com.badlogic.gdx.graphics.g2d.TextureRegion[] frames =
                EconomyBuildings.getTeleporterActiveAnimation().getKeyFrames();
        if (frames == null || frames.length == 0 || frames[0] == null)
            return;
        com.badlogic.gdx.graphics.g2d.TextureAtlas portalAtlas = new com.badlogic.gdx.graphics.g2d.TextureAtlas();
        portalAtlas.addRegion(PORTAL_GLYPH_NAME, frames[0]);
        font.addAtlas(portalAtlas);
        System.out.println("[TFR-MapView] registered the " + PORTAL_GLYPH + " glyph on the shared font as code point "
                + font.nameLookup.get(PORTAL_GLYPH_NAME, -1));
    }

    /**
     * Round 156 (user request: "Would it be possible to create little attack lines from the
     * attacking mage to the town he is heading? - Maybe as its own view, since it might clutter
     * the current view"). Its own overlay, exactly for that reason: the Details view already
     * carries Under Attack labels and garrison strength, and a line per mage on top of that is
     * unreadable.
     * <p>
     * scene2d has no line primitive, so each line is the minimap's own dot texture stretched to
     * the distance, one pixel tall, and rotated to the bearing - the standard trick, and it costs
     * no new art. Lines are re-laid from world coordinates on every zoom step (layoutAttacks())
     * and cleared by every other view - see attackEnds. Round 162 added the guard lines.
     */
    public void attacks() {
        lastOverlayMode = 0;
        setOverlayButtonStates(0);
        showBadges(false);
        clearDetails();
        clearAttacks();
        // The mage and guard dots from enter() stay put: a line reads as travelling FROM its dot,
        // so the old per-line "head" dot is redundant - and building it used to wipe every dot
        // first, which is why the guard dots vanished the moment this view opened.
        int day = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        int mages = 0, guards = 0;
        for (EnemySprite mage : WorldStage.getInstance().getTerritoryMages()) {
            PointOfInterest target = mage.territoryTarget;
            if (target == null)
                continue;
            // Same fog gate the dots use - a line would otherwise trace a mage the player cannot
            // see, straight to a town they have not found.
            int mageTileX = (int) (mage.getX() / WorldSave.getCurrentSave().getWorld().getTileSize());
            int mageTileY = (int) (mage.getY() / WorldSave.getCurrentSave().getWorld().getTileSize());
            if (!WorldSave.getCurrentSave().getWorld().isCurrentlyVisible(mageTileX, mageTileY))
                continue;
            attackEnds.add(new float[]{mage.getX(), mage.getY(), target.getCenter().x, target.getCenter().y});
            attackColors.add(GameHUD.getMageMarkerColor(mage.territoryColor));
            mages++;
        }
        // Round 162 (user: "draw lines on the mini-map line view for the guards on their way to a
        // town they are defending and back to the capitol if they are going back"). The guard dot's
        // own LIME for the outbound leg and a dimmed green for the way home, so a guard walking
        // away from a town never reads as one racing to defend it. No fog gate, as with the dots:
        // these are the player's own guards.
        for (forge.adventure.data.RoamingGuardData guard : forge.adventure.util.RoamingGuards.roster()) {
            PointOfInterest destination = forge.adventure.util.RoamingGuardRuntime.destination(guard, day);
            if (destination == null)
                continue;
            attackEnds.add(new float[]{guard.x, guard.y, destination.getCenter().x, destination.getCenter().y});
            attackColors.add(guard.returningHome ? GUARD_HOMEWARD : Color.LIME);
            guards++;
        }
        layoutAttacks();
        System.out.println("[TFR-MapView] attack overlay: " + mages + " mage(s) heading for a town, " + guards
                + " guard(s) on the road, " + attackLines.size() + " line(s) drawn at zoom " + img.getScaleX());
    }

    private void clearDetails() {
        for (TypingLabel detail : details)
            table.removeActor(detail);
        details.clear();
        detailAnchors.clear();
        selfNamedDetails.clear();
    }

    /**
     * Round 292 (user, with two screenshots: "When zooming out on the map, the numbers indicating reputation
     * don't stay aligned correctly"). The quest ([+GPS]) and bookmark ([+Star]) labels - "pins" - are laid out
     * from their WORLD anchors at the current zoom, as layoutDetails() has done for the overlay labels since
     * round 162. Three things were wrong with them, and the reputation numbers inherited all three because
     * they step aside for the pins: (1) enter() placed each pin before it had a size (a TypingLabel reads 0x0
     * until pack()), so its CORNER sat on the place and the pin hung up and to the right of it; (2) every zoom
     * step moved that corner as if it were a point of the map, but a label does not scale, so the pin drifted
     * by a twentieth of its size per step; (3) resolveLabelOverlaps() then pushed crowded pins DOWN on every
     * step and never back up. A pure function of anchor and zoom cannot drift.
     * <p>
     * Pins keep the bounded shift-down among themselves, but are never hidden: a bookmark or a quest target
     * that cannot find room stays on its own place, overlapping, rather than wandering off it.
     * <p>
     * A bookmark star is a BADGE: it sits just above its place, its bottom edge half a text line over the
     * centre, so the place's own number keeps the centre. Centred, the star pushed that number a line down -
     * which zoomed out is the next town: the user's screenshot, their Capitol's "6" reading as the town below.
     */
    private void layoutPins() {
        List<Rectangle> placed = Lists.newArrayList();
        for (int i = 0; i < pins.size() && i < pinAnchors.size(); i++) {
            TypingLabel pin = pins.get(i);
            float[] anchor = pinAnchors.get(i);
            boolean above = i < pinAbove.size() && pinAbove.get(i);
            float x = img.getScaleX() * getMapX(anchor[0]) + img.getX() - pin.getWidth() / 2;
            float ay = img.getScaleY() * getMapY(anchor[1]) + img.getY();
            float y = above ? ay + detailLineHeight() / 2 : ay - pin.getHeight() / 2;
            Rectangle rect = new Rectangle(x, y, pin.getWidth(), pin.getHeight());
            int shifts = 0;
            while (overlapsAny(rect, placed) && shifts < MAX_LABEL_SHIFTS) {
                rect.y -= pin.getHeight();
                shifts++;
            }
            if (overlapsAny(rect, placed))
                rect.y = y;
            placed.add(rect);
            pin.setPosition(rect.x, rect.y);
        }
    }

    /** Round 292: the mage, guard and legend dots, from their world anchors - the same reason as layoutPins(). */
    private void layoutMarkers() {
        for (int i = 0; i < mageMarkers.size() && i < markerAnchors.size(); i++) {
            Image marker = mageMarkers.get(i);
            float[] anchor = markerAnchors.get(i);
            marker.setPosition(img.getScaleX() * getMapX(anchor[0]) + img.getX() - marker.getWidth() / 2,
                    img.getScaleY() * getMapY(anchor[1]) + img.getY() - marker.getHeight() / 2);
        }
    }

    /**
     * Round 162 (user screenshot: "Under Attack" and Guards text "floating / not on a specific
     * town"). Lays every overlay label out again from its WORLD anchor at the current zoom, in
     * build order, with the same bounded shift-down rule placeDetailLabel() applies when the view
     * is built. The old zoom step transformed each label and then ran resolveLabelOverlaps(), which
     * can only ever move a label DOWN and never back - so every zoom-out pushed the crowded labels
     * further from their towns and no zoom-in brought them home. A pure function of anchor and zoom
     * cannot drift. A label that still finds no room at this zoom is hidden here, not parked
     * somewhere untrue, and comes back when the map is zoomed in.
     */
    private void layoutDetails() {
        // Round 292: one placement rule for build time and every zoom step - see placeDetail().
        List<Placed> placed = placedPins();
        for (int i = 0; i < details.size() && i < detailAnchors.size(); i++)
            placeDetail(i, placed);
    }

    private void clearAttacks() {
        for (Image line : attackLines)
            line.remove();
        attackLines.clear();
        attackEnds.clear();
        attackColors.clear();
    }

    /** (Re)draws the attack lines at the minimap's CURRENT scale and offset - the transform
     *  placeDetailLabel() uses - so a line drawn while zoomed lands on the map, and zoomIn/zoomOut
     *  call this instead of nudging the old lines along. */
    private void layoutAttacks() {
        for (Image line : attackLines)
            line.remove();
        attackLines.clear();
        for (int i = 0; i < attackEnds.size(); i++) {
            float[] p = attackEnds.get(i);
            float x1 = img.getScaleX() * getMapX(p[0]) + img.getX(), y1 = img.getScaleY() * getMapY(p[1]) + img.getY();
            float x2 = img.getScaleX() * getMapX(p[2]) + img.getX(), y2 = img.getScaleY() * getMapY(p[3]) + img.getY();
            float dx = x2 - x1, dy = y2 - y1;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 1f)
                continue;
            Image line = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
            line.setColor(attackColors.get(i));
            line.setSize(length, 1f);
            line.setOrigin(0f, 0.5f);
            line.setRotation((float) Math.toDegrees(Math.atan2(dy, dx)));
            line.setPosition(x1, y1);
            table.addActor(line);
            attackLines.add(line);
        }
    }

    public void zoomOut() {
        if (img.getScaleX()*0.9f > minZoom) {
            img.setPosition((scroll.getScrollX() + scroll.getWidth()/2) * 0.1f + 0.9f * img.getX(), (scroll.getMaxY() - scroll.getScrollY() + scroll.getHeight()/2) * 0.1f + 0.9f * img.getY());
            img.setScale(img.getScaleX() * 0.9f);
            miniMapPlayer.setPosition((scroll.getScrollX() + scroll.getWidth()/2) * 0.1f + 0.9f * miniMapPlayer.getX(), (scroll.getMaxY() - scroll.getScrollY() + scroll.getHeight()/2) * 0.1f + 0.9f * miniMapPlayer.getY());
            miniMapPlayer.setScale(miniMapPlayer.getScaleX() * 0.9f);
            // Round 292: everything drawn ON the map is laid out again from its world anchor at the new zoom -
            // see layoutPins(). The old loop moved each label's bottom-left corner as if it were a point of the
            // map, which drifts anything that does not scale, and resolveLabelOverlaps() then pushed the quest
            // and bookmark labels further down on every step.
            layoutPins();
            layoutMarkers();
            layoutDetails();
            layoutAttacks();
        }
    }
    public void zoomIn() {
        if (img.getScaleX()*1.1f < maxZoom) {
            img.setPosition(-(scroll.getScrollX() + scroll.getWidth()/2) * 0.1f + 1.1f * img.getX(), -(scroll.getMaxY() - scroll.getScrollY() + scroll.getHeight()/2) * 0.1f + 1.1f * img.getY());
            img.setScale(img.getScaleX() * 1.1f);
            miniMapPlayer.setPosition(-(scroll.getScrollX() + scroll.getWidth()/2) * 0.1f + 1.1f * miniMapPlayer.getX(), -(scroll.getMaxY() - scroll.getScrollY() + scroll.getHeight()/2) * 0.1f + 1.1f * miniMapPlayer.getY());
            miniMapPlayer.setScale(miniMapPlayer.getScaleX() * 1.1f);
            // Round 292: everything drawn ON the map is laid out again from its world anchor at the new zoom -
            // see layoutPins(). The old loop moved each label's bottom-left corner as if it were a point of the
            // map, which drifts anything that does not scale, and resolveLabelOverlaps() then pushed the quest
            // and bookmark labels further down on every step.
            layoutPins();
            layoutMarkers();
            layoutDetails();
            layoutAttacks();
        }
    }

    // Round 292: resolveLabelOverlaps() lived here. It could only push a quest or bookmark label DOWN, ran on
    // every zoom step, and so walked them away from their places; layoutPins() replaced it.

    // Extracted so the fog-of-war debug toggle (GameHUD) can force an immediate refresh here too,
    // instead of only updating on the next time this scene is entered.
    // Engine merge 09.11: upstream's enter() moved to Assets.getNewMiniMapTexture(), which keeps ONE texture and
    // skips the upload when the Pixmap is the same object (hashCode). This plane repaints fog of war and territory
    // into that same Pixmap in place, so the cached texture would freeze the world map at its first image - the map
    // keeps its own texture and rebuilds it on every refresh instead.
    public void refreshMap() {
        if (miniMapTexture != null)
            miniMapTexture.dispose();
        miniMapTexture = new Texture(WorldSave.getCurrentSave().getWorld().getBiomeImage());
        img.setSize(WorldSave.getCurrentSave().getWorld().getBiomeImage().getWidth(), WorldSave.getCurrentSave().getWorld().getBiomeImage().getHeight());
        img.getParent().setSize(WorldSave.getCurrentSave().getWorld().getBiomeImage().getWidth(), WorldSave.getCurrentSave().getWorld().getBiomeImage().getHeight());
        img.setDrawable(new TextureRegionDrawable(miniMapTexture));
    }

    @Override
    public void enter() {
        ui.fitToUICanvas(); // engine merge 12.16 (upstream #13269): the pane added in code follows the layout's map element
        Actor mapArea = ui.findActor("map");
        if (mapArea != null)
            scroll.setSize(mapArea.getWidth(), mapArea.getHeight());
        refreshMap();
        miniMapPlayer.setDrawable(new TextureRegionDrawable(Current.player().avatar()));
        // Round 538: a card-art portrait is 256 px - the marker keeps the 16-unit size of the pixel portraits.
        miniMapPlayer.setSize(Math.min(16, Current.player().avatar().getRegionWidth()),
                Math.min(16, Current.player().avatar().getRegionHeight()));
        avatarX = getMapX(WorldStage.getInstance().getPlayerSprite().getX()) - miniMapPlayer.getWidth() / 2;
        avatarY = getMapY(WorldStage.getInstance().getPlayerSprite().getY()) - miniMapPlayer.getHeight() / 2;
        miniMapPlayer.setPosition(avatarX, avatarY);
        miniMapPlayer.layout();
        scroll.scrollTo(avatarX, avatarY, miniMapPlayer.getWidth(), miniMapPlayer.getHeight(), true, true);
        if (focus != null) { // round 865: the quest log's Show on Map - this once, centered there instead
            scroll.scrollTo(getMapX(focus.x) - miniMapPlayer.getWidth() / 2, getMapY(focus.y) - miniMapPlayer.getHeight() / 2,
                    miniMapPlayer.getWidth(), miniMapPlayer.getHeight(), true, true);
            System.out.println("[TFR-Pillage] Show on Map: the world map opens centered on " + (int) focus.x + "," + (int) focus.y);
            focus = null;
        }
        rebuildPlaces();
        drawPins(); // engine merge 12.09: quest, target, cleared and bookmark pins, laid out by layoutPins()

        // Clear-then-rebuild rather than diffing: re-entering without a done() in between (or
        // after a mage arrived/died) must never stack or strand stale dots.
        for (Image marker : mageMarkers)
            marker.remove();
        mageMarkers.clear();
        markerAnchors.clear(); // round 292
        badgeMarkers.clear(); // round 768
        for (EnemySprite mage : WorldStage.getInstance().getTerritoryMages()) {
            // Same fog-of-war gate as the corner minimap's dots (GameHUD.updateMageMinimapMarkers):
            // only mages inside REVEALED territory - player vision or a player-owned town's own
            // area - get a dot; isCurrentlyVisible() returns true for everything when fog is off.
            int mageTileX = (int) (mage.getX() / WorldSave.getCurrentSave().getWorld().getTileSize());
            int mageTileY = (int) (mage.getY() / WorldSave.getCurrentSave().getWorld().getTileSize());
            if (!WorldSave.getCurrentSave().getWorld().isCurrentlyVisible(mageTileX, mageTileY))
                continue;
            Image marker = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
            marker.setColor(GameHUD.getMageMarkerColor(mage.territoryColor));
            table.addActor(marker);
            marker.setPosition(getMapX(mage.getX()) - marker.getWidth() / 2, getMapY(mage.getY()) - marker.getHeight() / 2);
            mageMarkers.add(marker);
            markerAnchors.add(new float[]{mage.getX(), mage.getY()}); // round 292
        }

        // Roaming guard dots (round 152, user request: "can we add a dot on the mini-map for our
        // Roaming Guards"). Deliberately in the same mageMarkers list as the attacker dots above:
        // that list is what zoomIn/zoomOut re-position and what enter() clears, so a separate one
        // would detach from the map on the first zoom. Green rather than a territory color, so a
        // friendly dot never reads as another incoming mage. No fog gate - these are the player's
        // own guards and their position is not a secret from them.
        for (forge.adventure.data.RoamingGuardData guard : forge.adventure.util.RoamingGuards.roster()) {
            if (!guard.deployed)
                continue;
            Image marker = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
            marker.setColor(com.badlogic.gdx.graphics.Color.LIME);
            table.addActor(marker);
            marker.setPosition(getMapX(guard.x) - marker.getWidth() / 2, getMapY(guard.y) - marker.getHeight() / 2);
            mageMarkers.add(marker);
            markerAnchors.add(new float[]{guard.x, guard.y}); // round 292
        }

        // Round 239: sighted legends, in gold. In mageMarkers for the same reason the guard dots are - that
        // list is what zooming re-positions and what enter() clears. No fog gate: the sighting was announced.
        int legendDots = 0;
        for (EnemySprite legend : WorldStage.getInstance().getLegendSightings()) {
            Image marker = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
            marker.setColor(com.badlogic.gdx.graphics.Color.GOLD);
            table.addActor(marker);
            marker.setPosition(getMapX(legend.getX()) - marker.getWidth() / 2, getMapY(legend.getY()) - marker.getHeight() / 2);
            mageMarkers.add(marker);
            markerAnchors.add(new float[]{legend.getX(), legend.getY()}); // round 292
            legendDots++;
        }
        // Round 814: the Temple's Wrath hunter, in its color and larger - announced, so no fog gate. In mageMarkers so
        // zooming moves it.
        EnemySprite wrath = forge.adventure.util.WrathHunt.hunter();
        if (wrath != null) {
            Image marker = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
            marker.setColor(GameHUD.getMageMarkerColor(forge.adventure.util.WrathHunt.huntedColor()));
            marker.setSize(marker.getWidth() * 1.75f, marker.getHeight() * 1.75f);
            table.addActor(marker);
            marker.setPosition(getMapX(wrath.getX()) - marker.getWidth() / 2, getMapY(wrath.getY()) - marker.getHeight() / 2);
            mageMarkers.add(marker);
            markerAnchors.add(new float[]{wrath.getX(), wrath.getY()});
        }
        // Round 478: a whole treasure map's X (util/TreasureHunt) - a map mark, no fog gate. In mageMarkers so zooming moves it.
        com.badlogic.gdx.graphics.g2d.Sprite xMark = Config.instance().getItemSprite("Exit");
        if (xMark != null) {
            int ts = WorldSave.getCurrentSave().getWorld().getTileSize();
            for (int[] x : forge.adventure.util.TreasureHunt.xMarks(WorldSave.getCurrentSave().getWorld())) {
                Image marker = new Image(xMark);
                float wx = x[0] * ts + ts / 2f, wy = x[1] * ts + ts / 2f;
                table.addActor(marker);
                marker.setPosition(getMapX(wx) - marker.getWidth() / 2, getMapY(wy) - marker.getHeight() / 2);
                mageMarkers.add(marker);
                markerAnchors.add(new float[]{wx, wy});
            }
        }
        // Round 488: with the Cartographer's Compass, every obelisk standing right now - its own sprite, no fog gate.
        for (int[] ob : forge.adventure.util.TreasureHunt.obeliskMarks(WorldSave.getCurrentSave().getWorld())) {
            com.badlogic.gdx.graphics.g2d.Sprite obelisk = Config.instance().getAtlasSprite(
                    forge.adventure.util.TreasureHunt.OBELISK_ATLAS, forge.adventure.util.TreasureHunt.OBELISK_REGIONS[ob[2]]);
            if (obelisk == null)
                continue;
            int ts = WorldSave.getCurrentSave().getWorld().getTileSize();
            Image marker = new Image(obelisk);
            marker.setSize(8f, 16f);
            float wx = ob[0] * ts + ts / 2f, wy = ob[1] * ts + ts;
            table.addActor(marker);
            marker.setPosition(getMapX(wx) - marker.getWidth() / 2, getMapY(wy) - marker.getHeight() / 2);
            mageMarkers.add(marker);
            markerAnchors.add(new float[]{wx, wy});
        }
        // Round 760: each specialized town's badge (TownSpecialties.badge), centered on a corner of its map icon. Drawn at
        // 16 units; in mageMarkers so zooming moves it. Round 765: top-right unless another icon or badge is there - see
        // badgeAnchors().
        int badges = 0;
        for (Object[] row : badgeAnchors()) {
            Image marker = new Image((com.badlogic.gdx.graphics.g2d.Sprite) row[0]);
            marker.setSize(16f, 16f);
            marker.setVisible(false); // round 768: the Names view shows it - see showBadges()
            badgeMarkers.add(marker);
            table.addActor(marker);
            mageMarkers.add(marker);
            markerAnchors.add((float[]) row[1]);
            badges++;
        }
        layoutMarkers(); // round 292: the same placement every zoom step uses
        if (badges > 0)
            System.out.println("[TFR-Specialty] World Map: " + badges + " town badge(s)");
        if (legendDots > 0)
            System.out.println("[TFR-MapView] " + legendDots + " sighted legend(s) marked in gold");

        setOverlayButtonStates(0);
        TextraButton zoomInButton = ui.findActor("zoomIn");
        if (zoomInButton != null) {
            zoomInButton.setVisible(true);
            zoomInButton.setDisabled(false);
        }
        TextraButton zoomOutButton = ui.findActor("zoomOut");
        if (zoomOutButton != null) {
            zoomOutButton.setVisible(true);
            zoomOutButton.setDisabled(false);
        }
        // Restore last overlay mode
        if (lastOverlayMode == 1) details();
        else if (lastOverlayMode == 2) events();
        else if (lastOverlayMode == 3) reputation();

        super.enter();
    }
    private static final String[] BADGE_CORNERS = {"top-right", "top-left", "bottom-right", "bottom-left"};

    /**
     * Round 765 (the user: "When a town's badge would cover another map icon at its top-right corner, move it to the
     * first free corner"): {sprite, world anchor} for each specialized town's badge. Each badge is a 16 map-pixel square
     * centered on a corner of its town's drawn icon (World.mapIconPixelRect, map-image pixels, y down - the view is
     * built at zoom 1, where one unit is one map pixel), tried top-right, top-left, bottom-right, bottom-left; the first
     * that overlaps no other place's icon and no badge placed before it wins, else top-right. Worked out once per build,
     * from every active place whether fogged or not, so a badge does not move as the fog lifts.
     */
    private List<Object[]> badgeAnchors() {
        List<Object[]> out = Lists.newArrayList();
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        List<Object[]> towns = forge.adventure.util.TownSpecialties.badgedTowns();
        if (towns.isEmpty())
            return out;
        int ts = world.getTileSize();
        int mm = Math.max(1, world.getData().miniMapTileSize);
        int heightPx = world.getHeightInTiles() * mm;
        List<int[]> icons = Lists.newArrayList();
        List<String> iconNames = Lists.newArrayList();
        List<PointOfInterest> iconPois = Lists.newArrayList();
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            int[] r = world.mapIconPixelRect(poi);
            if (r == null)
                continue;
            icons.add(r);
            iconNames.add(poi.getDisplayName());
            iconPois.add(poi);
        }
        for (Object[] row : towns) {
            PointOfInterest town = (PointOfInterest) row[0];
            com.badlogic.gdx.graphics.g2d.Sprite art = forge.adventure.util.TownSpecialties.badge(
                    (forge.adventure.util.TownSpecialties.Specialty) row[1]);
            if (art == null)
                continue;
            int[] own = world.mapIconPixelRect(town);
            if (own == null) { // no drawn icon: round 760's 20-pixel square on the town's center
                float cx = town.getCenter().x / ts * mm, cy = heightPx - town.getCenter().y / ts * mm;
                own = new int[]{Math.round(cx) - 10, Math.round(cy) - 10, 20, 20};
            }
            float[][] corners = {{own[0] + own[2], own[1]}, {own[0], own[1]},
                    {own[0] + own[2], own[1] + own[3]}, {own[0], own[1] + own[3]}};
            int pick = -1;
            String covered = null;
            for (int c = 0; c < corners.length && pick < 0; c++) {
                String hit = null;
                float bx = corners[c][0] - 8f, by = corners[c][1] - 8f;
                for (int i = 0; i < icons.size() && hit == null; i++) {
                    int[] r = icons.get(i);
                    if (iconPois.get(i) != town && bx < r[0] + r[2] && r[0] < bx + 16f && by < r[1] + r[3] && r[1] < by + 16f)
                        hit = iconNames.get(i);
                }
                if (c == 0)
                    covered = hit;
                if (hit == null)
                    pick = c;
            }
            if (pick < 0) {
                pick = 0; // every corner covered: keep top-right
                System.out.println("[TFR-Specialty] badge corner: " + town.getDisplayName()
                        + " -> top-right, no free corner (top-right covered " + covered + ")");
            } else if (pick > 0) {
                System.out.println("[TFR-Specialty] badge corner: " + town.getDisplayName() + " -> "
                        + BADGE_CORNERS[pick] + " (top-right covered " + covered + ")");
            }
            float[] corner = corners[pick];
            // later badges avoid this one: it joins the icons as a 16-pixel square with no place behind it
            icons.add(new int[]{Math.round(corner[0]) - 8, Math.round(corner[1]) - 8, 16, 16});
            iconNames.add(town.getDisplayName() + "'s badge");
            iconPois.add(null);
            out.add(new Object[]{art, new float[]{corner[0] / mm * ts, (heightPx - corner[1]) / mm * ts}});
        }
        return out;
    }

    // Round 249: callers placing something ON a point of interest pass its getCenter() - World.redrawPoiMarkers()
    // centers each map icon there (stock centered it on the POI's bottom-left corner, getPosition()).
    float getMapX(float posX) {
        return (posX / (float) WorldSave.getCurrentSave().getWorld().getTileSize() / (float) WorldSave.getCurrentSave().getWorld().getWidthInTiles()) * img.getWidth();
    }
    float getMapY(float posY) {
        return (posY / (float) WorldSave.getCurrentSave().getWorld().getTileSize() / (float) WorldSave.getCurrentSave().getWorld().getHeightInTiles()) * img.getHeight();
    }

    public void clearBookMarks() {
        if (bookmark != null)
            bookmark.clear();
    }
}
