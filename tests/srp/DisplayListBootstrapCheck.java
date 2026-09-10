// SPDX-License-Identifier: LGPL-3.0-only
import com.gtnewhorizons.retrofuturabootstrap.Main;
import com.gtnewhorizons.retrofuturabootstrap.RfbSystemClassLoader;
import com.gtnewhorizons.retrofuturabootstrap.SharedConfig;
import com.gtnewhorizons.retrofuturabootstrap.plugin.PluginLoader;
import org.apache.logging.log4j.LogManager;

import java.io.File;
import java.lang.reflect.Modifier;

public final class DisplayListBootstrapCheck {
    public static void main(String[] arguments) throws Throwable {
        Main.compatLoader = (RfbSystemClassLoader) ClassLoader.getSystemClassLoader();
        boolean child = arguments.length > 1 && arguments[1].equals("child");
        Main.launchLoader = child ? new net.minecraft.launchwrapper.LaunchClassLoader(Main.compatLoader.getURLs()) : Main.compatLoader;
        Main.initialGameDir = new File(arguments[0]);
        Main.logger = LogManager.getLogger("DisplayListBootstrapCheck");
        PluginLoader.initializePlugins();
        boolean disabled = arguments.length > 1 && arguments[1].equals("disabled");
        boolean registered = SharedConfig.getRfbTransformers().stream().anyMatch(handle -> handle.id().equals("celeritas-display-list:display-list-state"));
        if (registered == disabled) {
            throw new AssertionError("Incorrect display-list transformer registration");
        }
        boolean batchRegistered = SharedConfig.getRfbTransformers().stream().anyMatch(handle -> handle.id().equals("celeritas-display-list:batch-state"));
        if (batchRegistered == disabled) throw new AssertionError("Incorrect batch state transformer registration");
        Main.compatLoader.findClass("org.lwjgl.opengl.GL11");
        if (disabled && !Modifier.isNative(Class.forName("org.lwjgl.opengl.GL11", true, Main.compatLoader)
                .getMethod("glNewList", int.class, int.class).getModifiers())) {
            throw new AssertionError("Disabled tracking did not retain the native binding");
        }
        Class.forName("DisplayListStateCheck", true, Main.compatLoader)
                .getMethod("main", String[].class).invoke(null, (Object) new String[]{disabled ? "rfb-fallback" : "rfb"});
        Class.forName("BatchStateCheck", true, Main.compatLoader)
                .getMethod("main", String[].class).invoke(null, (Object) (disabled ? new String[]{"disabled"} : new String[0]));
        if (child) {
            String state = "org.taumc.celeritas.core.rfb.state.BatchGlState";
            if (Class.forName(state, false, Main.launchLoader.asURLClassLoader()) != Class.forName(state, false, Main.compatLoader)) {
                throw new AssertionError("Launch and GL loaders have different state-cache classes");
            }
            System.out.println("PASS LaunchClassLoader shares the GL state-cache class");
        }
        System.out.println("PASS packaged RFB " + (disabled ? "opt-out" : "discovery") + " and native OpenGL checks");
    }
}
