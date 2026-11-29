package pl.tomgirl.pylon.fabric;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.transformers.TreeTransformer;

import pl.tomgirl.pylon.window.DirectWindowAlpha;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@SuppressWarnings("unused")
public class MixinPlugin implements IMixinConfigPlugin {
    static {
        try {
            ClassLoader knotClassLoader = MixinPlugin.class.getClassLoader(); // net.fabricmc.loader.impl.launch.knot.KnotClassLoader
            Field delegateField = knotClassLoader.getClass().getDeclaredField("delegate");
            delegateField.setAccessible(true);
            Object delegate = delegateField.get(knotClassLoader); // net.fabricmc.loader.impl.launch.knot.KnotClassDelegate
            Field mixinTransformerField = delegate.getClass().getDeclaredField("mixinTransformer");
            mixinTransformerField.setAccessible(true);
            mixinTransformerField.set(delegate, new MixinTransformer((TreeTransformer) mixinTransformerField.get(delegate)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean shouldApplyMixin(String s, String s1) {
        return true;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    static boolean useArgentumOpacity() {
        FabricLoader loader = FabricLoader.getInstance();
        return Boolean.getBoolean(DirectWindowAlpha.EXPERIMENT_PROPERTY)
            && System.getProperty("os.name", "").startsWith("Windows")
            && loader.isModLoaded("argentum") && loader.isModLoaded("mixinextras")
            && loader.getModContainer("minecraft").map(mod ->
                mod.getMetadata().getVersion().getFriendlyString().equals("1.8.9")).orElse(false);
    }

    @Override
    public List<String> getMixins() {
        return useArgentumOpacity() ? Arrays.asList("DirectWorldMixin", "FrameStartMixin") : null;
    }

    @Override
    public void onLoad(String s) {
    }

    @Override
    public void acceptTargets(Set<String> set, Set<String> set1) {
    }

    @Override
    public void preApply(String s, ClassNode classNode, String s1, IMixinInfo iMixinInfo) {
    }

    @Override
    public void postApply(String s, ClassNode classNode, String s1, IMixinInfo iMixinInfo) {
    }
}