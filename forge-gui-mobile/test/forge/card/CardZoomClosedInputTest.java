package forge.card;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.Color;
import forge.assets.FSkinColor;
import forge.gui.GuiBase;
import forge.gui.interfaces.IGuiBase;
import forge.item.InventoryItem;
import org.testng.AssertJUnit;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * TFR round 1135 (logs-1210 P3-65): a swipe that ends after the card zoom closed threw
 * {@code NullPointerException} in {@code CardZoom.getCardView} and showed the bug-report dialog.
 * {@code Forge.MainInputProcessor} sends the fling to the listeners it collected at touch-down, so the
 * closed zoom still gets it after {@code finishHide} has set {@code cardViewsToClearObject} to null.
 * <p>
 * The test runs the real {@code CardZoom}: it puts the singleton in the state {@code finishHide} leaves
 * (hidden, the list kept, the view map null) and sends the input. No libGDX app or skin is loaded: do-nothing
 * {@code Gdx.app}, {@code Gdx.graphics} and GUI proxies let the static setup of {@code FOverlay}, {@code Utils} and
 * the preferences run, and the overlay's two base colors are seeded
 * with plain colors. The zoom is never drawn.
 */
public class CardZoomClosedInputTest {

    /** A non-card inventory item: getCardView's map branch, the shape of the log's RewardActor branch. */
    private static final class Item implements InventoryItem {
        private final String name;
        Item(String name) { this.name = name; }
        @Override public String getName() { return name; }
        @Override public String getItemType() { return "Test"; }
        @Override public String getImageKey(boolean altState) { return ""; }
    }

    private static final class Handler implements CardZoom.ActivateHandler {
        int activated = -1;
        @Override public String getActivateAction(int index) { return "Play"; }
        @Override public void setSelectedIndex(int index) { }
        @Override public void activate(int index) { activated = index; }
    }

    private static CardZoom zoom;
    private static IGuiBase previousGui;

    @SuppressWarnings("unchecked")
    @BeforeClass
    public void seedSkinColors() throws Exception {
        // FOverlay's static Timer.Task needs an app and Utils' static sizes read the screen; nothing is ever drawn
        if (Gdx.app == null) Gdx.app = stub(Application.class);
        if (Gdx.graphics == null) Gdx.graphics = stub(Graphics.class);
        // CardZoom's static prefs = FModel.getPreferences(): ForgeConstants reads the assets folder from the GUI
        previousGui = GuiBase.getInterface();
        if (previousGui == null) GuiBase.setInterface(stub(IGuiBase.class));
        Field f = FSkinColor.class.getDeclaredField("baseColors");
        f.setAccessible(true);
        HashMap<FSkinColor.Colors, FSkinColor> base = (HashMap<FSkinColor.Colors, FSkinColor>) f.get(null);
        base.putIfAbsent(FSkinColor.Colors.CLR_OVERLAY, FSkinColor.getStandardColor(Color.BLACK));
        base.putIfAbsent(FSkinColor.Colors.ADV_CLR_OVERLAY, FSkinColor.getStandardColor(Color.BLACK));
        zoom = (CardZoom) field("cardZoom").get(null);
    }

    /** A do-nothing libGDX interface: a 800x480 screen at 60 pixels per cm, every other call a no-op. */
    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getWidth": case "getBackBufferWidth": return 800;
                case "getHeight": case "getBackBufferHeight": return 480;
                case "getPpcX": case "getPpcY": return 60f;
                case "getAssetsDir": return "../forge-gui/";
                default: break;
            }
            Class<?> r = method.getReturnType();
            if (r == boolean.class) return false;
            if (r == int.class) return 0;
            if (r == long.class) return 0L;
            if (r == float.class) return 0f;
            if (r == double.class) return 0d;
            if (r == String.class) return "";
            return null;
        }));
    }

    @AfterClass(alwaysRun = true)
    public void restoreGui() {
        GuiBase.setInterface(previousGui);
    }

    private static Field field(String name) throws Exception {
        Field f = CardZoom.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void set(String name, Object value) throws Exception {
        field(name).set(null, value);
    }

    /** What finishHide leaves: hidden, not fanned, the list and handler kept, the view map null. */
    @BeforeMethod
    public void closedZoom() throws Exception {
        List<Object> items = new ArrayList<>();
        items.add(new Item("A"));
        items.add(new Item("B"));
        items.add(new Item("C"));
        set("items", items);
        set("currentIndex", 0);
        set("cardViewsToClearObject", null);
        set("fanActive", false);
        set("closing", false);
        set("isAdvBack", false);
        set("currentActivateAction", null);
        set("activateHandler", null);
        AssertJUnit.assertFalse("the zoom starts hidden", zoom.isVisible());
    }

    @Test
    public void flingOnAClosedZoomDoesNothing() {
        zoom.fling(-300f, 0f); // next card: the log's CardZoom.fling -> incrementCard -> getCardView
        zoom.fling(300f, 0f);
        zoom.fling(0f, 300f);
    }

    @Test
    public void flingOnAClosedZoomActivatesNothing() throws Exception {
        Handler handler = new Handler();
        set("activateHandler", handler);
        set("currentActivateAction", "Play");
        zoom.fling(0f, -300f); // swipe up = activate, on a zoom that is gone
        AssertJUnit.assertEquals(-1, handler.activated);
    }

    @Test
    public void tapOnAClosedZoomDoesNothing() throws Exception {
        set("isAdvBack", true); // a tap would close again and go Forge.back()
        zoom.tap(10f, 10f, 1);
    }

    @Test
    public void incrementCardWithTheViewMapGoneDoesNothing() throws Exception {
        Method m = CardZoom.class.getDeclaredMethod("incrementCard", int.class);
        m.setAccessible(true);
        m.invoke(null, 1);
        AssertJUnit.assertEquals(0, field("currentIndex").getInt(null));
        set("items", null); // resetForMatchEnd's state
        m.invoke(null, 1);
    }
}
