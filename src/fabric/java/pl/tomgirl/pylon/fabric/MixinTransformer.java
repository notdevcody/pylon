package pl.tomgirl.pylon.fabric;

import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.transformers.TreeTransformer;
import pl.tomgirl.pylon.game.GameTransformer;

public class MixinTransformer<T extends TreeTransformer & IMixinTransformer> extends MixinTransformerDelegate<T> {
    private final boolean useArgentumOpacity = MixinPlugin.useArgentumOpacity();

    MixinTransformer(T delegate) throws Exception {
        this.delegate = delegate;
    }

    @Override
    public byte[] transformClassBytes(String name, String transformedName, byte[] bytecode) {
        if (bytecode == null) {
            return super.transformClassBytes(name, transformedName, null);
        }

        if (name.startsWith("pl.tomgirl.pylon")) {
            return super.transformClassBytes(name, transformedName, bytecode);
        }

        byte[] transformed = GameTransformer.transform(bytecode);
        if (transformed != null) {
            bytecode = transformed;
        }

        byte[] mixed = super.transformClassBytes(name, transformedName, bytecode);
        return useArgentumOpacity ? AlphaCallSites.transform(transformedName != null ? transformedName : name, mixed) : mixed;
    }
}