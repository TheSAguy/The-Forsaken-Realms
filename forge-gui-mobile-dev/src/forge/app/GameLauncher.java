package forge.app;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Graphics.DisplayMode;
import com.badlogic.gdx.Graphics.Monitor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Clipboard;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import com.badlogic.gdx.graphics.glutils.HdpiMode;
import forge.util.HWInfo;
import forge.Forge;
import forge.adventure.data.SettingData;
import forge.adventure.util.Config;
import io.sentry.protocol.Device;
import io.sentry.protocol.OperatingSystem;
import org.lwjgl.system.Configuration;
import oshi.SystemInfo;

import java.nio.file.Files;
import java.nio.file.Paths;

public class GameLauncher {
    public GameLauncher(final String versionString, final String[] args) {
        String assetsDir = Files.exists(Paths.get("./res")) ? "./" : "../forge-gui/";

        // Place the file "switch_orientation.ini" to your assets folder to make the game switch to landscape orientation (unless desktopMode = true)
        String switchOrientationFile = assetsDir + "switch_orientation.ini";
        // This should fix MAC-OS startup without the need for -XstartOnFirstThread parameter
        Lwjgl3ApplicationConfiguration.useGlfwAsync();
        //increase MemoryStack to 1MB, default is 64kb
        Configuration.STACK_SIZE.set(1024);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        HWInfo hw = null;
        try {
            SystemInfo si = new SystemInfo();
            // Device Info
            Device device = new Device();
            device.setId(si.getHardware().getComputerSystem().getHardwareUUID());
            device.setName(si.getHardware().getComputerSystem().getManufacturer() + " - " + si.getHardware().getComputerSystem().getModel());
            device.setModel(si.getHardware().getComputerSystem().getModel());
            device.setManufacturer(si.getHardware().getComputerSystem().getManufacturer());
            device.setMemorySize(si.getHardware().getMemory().getTotal());
            device.setChipset(si.getHardware().getComputerSystem().getBaseboard().getManufacturer() + " " + si.getHardware().getComputerSystem().getBaseboard().getModel());
            device.setCpuDescription(si.getHardware().getProcessor().getProcessorIdentifier().getName());
            // OS Info
            OperatingSystem os = new OperatingSystem();
            os.setName(si.getOperatingSystem().getFamily());
            os.setVersion(si.getOperatingSystem().getVersionInfo().getVersion());
            os.setBuild(si.getOperatingSystem().getVersionInfo().getBuildNumber());
            os.setRawDescription(si.getOperatingSystem() + " x" + si.getOperatingSystem().getBitness());
            hw = new HWInfo(device, os, false);
        } catch (Exception e) {
             e.printStackTrace();
        }

        // Retrieve command line parameters
        Integer widthArg = null;
        Integer heightArg = null;
        boolean portraitArg = false;
        boolean landscapeArg = false;
        for(String arg : args) {
            if(arg.startsWith("width=")) widthArg = Integer.parseInt(arg.substring(6));
            else if(arg.startsWith("height=")) heightArg = Integer.parseInt(arg.substring(7));
            else if(arg.equalsIgnoreCase("portrait")) portraitArg = true;
            else if(arg.equalsIgnoreCase("landscape")) landscapeArg = true;
        }

        boolean hasBothDims = widthArg != null && heightArg != null;
        // Only disable desktop auto-orientation when the user *really* overrides it
        boolean overrideOrientation = portraitArg || landscapeArg || hasBothDims;
        Forge.setDesktopAutoOrientation(!overrideOrientation);

        // Determine desired portrait/landscape only if we are overriding orientation.
        boolean isPortrait = false;
        if (portraitArg) isPortrait = true;
        else if (landscapeArg) isPortrait = false;
        else if (hasBothDims) isPortrait = heightArg > widthArg;

        ApplicationListener start = Forge.getApp(hw, new Lwjgl3Clipboard(), new Main.DesktopAdapter(switchOrientationFile),
            assetsDir, isPortrait, false, 0);

        // Initialize window size
        int windowWidth, windowHeight;

        if (widthArg != null || heightArg != null) {
            float aspect = getPrimaryScreenAspect();

            // If explicit portrait/landscape requested, coerce aspect direction
            if (portraitArg && aspect > 1f) aspect = 1f / aspect;
            if (landscapeArg && aspect < 1f) aspect = 1f / aspect;

            if (widthArg != null && heightArg == null) {
                windowWidth = widthArg;
                windowHeight = Math.max(1, Math.round(windowWidth / aspect));
            } else if (heightArg != null && widthArg == null) {
                windowHeight = heightArg;
                windowWidth = Math.max(1, Math.round(windowHeight * aspect));
            } else { // both provided
                windowWidth = widthArg;
                windowHeight = heightArg;
            }
        } else {
            windowWidth = Config.instance().getSettingData().width;
            windowHeight = Config.instance().getSettingData().height;
        }
        // If user explicitly overrode orientation, normalize by swapping
        if (overrideOrientation && isPortrait == windowHeight < windowWidth) {
            int tmp = windowHeight; windowHeight = windowWidth; windowWidth = tmp;
        }

        final SettingData settings = Config.instance().getSettingData();
        //not offered on macOS, where the menu bar and Dock would still cover the window
        final boolean borderless = settings.fullScreen && settings.borderlessFullScreen && !forge.util.OperatingSystem.isMac();
        Forge.setBorderlessFullscreen(borderless);
        if (borderless && forge.util.OperatingSystem.isUnix()) {
            //Linux desktops keep their panels above any window without the fullscreen state, which a borderless window
            //never gets: use fullscreen at the desktop resolution, just without minimizing when another app takes focus
            config.setFullscreenMode(Lwjgl3ApplicationConfiguration.getDisplayMode());
            config.setAutoIconify(false);
        } else if (borderless) {
            //a borderless window over the primary monitor: on Windows exclusive fullscreen is kept on top, so this lets
            //another app or monitor come up normally instead of the game having to minimize itself
            final Monitor monitor = Lwjgl3ApplicationConfiguration.getPrimaryMonitor();
            final DisplayMode mode = Lwjgl3ApplicationConfiguration.getDisplayMode(monitor);
            config.setDecorated(false);
            config.setWindowedMode(mode.width, mode.height);
            config.setWindowPosition(monitor.virtualX, monitor.virtualY);
            config.setResizable(false);
        } else if (settings.fullScreen) {
            config.setFullscreenMode(Lwjgl3ApplicationConfiguration.getDisplayMode());
            config.setAutoIconify(true);
        } else {
            config.setWindowedMode(windowWidth, windowHeight);
            config.setResizable(false);
        }
        config.setHdpiMode(HdpiMode.Logical);
        // The Forsaken Realms standalone: this fork ships as its own game (Forge credited in
        // CREDITS/README per GPL); keep the engine version visible for bug reports. Round 755: shown as
        // "v.<version>", the splash's own format, without the word Forge.
        config.setTitle("The Forsaken Realms (v." + versionString + ")");
        config.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public boolean closeRequested() {
                //use the device adpater to exit properly
                if (Forge.safeToClose)
                    Forge.exit(true);
                return false;
            }

            @Override
            public void focusGained() {
                super.focusGained();
                Forge.setWindowFocus(true);
            }

            @Override
            public void focusLost() {
                super.focusLost();
                Forge.setWindowFocus(false);
            }
        });

        // Real running-window/taskbar icon (user request 2026-08-17: "create a real Icon...
        // use that for the Icon to launch the game"). Nothing set this before - the window used
        // whatever LWJGL3/GLFW's OS-level default fell back to. Uses the same assetsDir ("./" for
        // a deployed install where ./res exists alongside the jar, "../forge-gui/" for a dev
        // run) already resolved above, built into an absolute path so this works regardless of
        // FileType.Internal's classpath-vs-working-directory ambiguity in a packaged jar.
        String iconDir = assetsDir + "res" + java.io.File.separator + "skins" + java.io.File.separator + "default" + java.io.File.separator;
        String[] iconSizes = {"256", "128", "64", "32", "16"};
        java.util.List<String> iconPaths = new java.util.ArrayList<>();
        for (String size : iconSizes) {
            java.io.File iconFile = new java.io.File(iconDir + "adv_icon_" + size + ".png");
            if (iconFile.exists())
                iconPaths.add(iconFile.getAbsolutePath());
        }
        if (!iconPaths.isEmpty())
            config.setWindowIcon(com.badlogic.gdx.Files.FileType.Absolute, iconPaths.toArray(new String[0]));

        new Lwjgl3Application(start, config);
    }

    private static float getPrimaryScreenAspect() {
        DisplayMode dm = Lwjgl3ApplicationConfiguration.getDisplayMode();
        if (dm == null || dm.height == 0) return 16f / 9f; // sane fallback
        return (float) dm.width / (float) dm.height; // width/height
    }
}
