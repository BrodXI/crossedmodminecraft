package com.branrod.crossednomad.mixin;

import java.util.Map;
import net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fabric's synchronous native node classification calls the registry even
 * when nobody has registered a provider. Avoid the identity hash/probe in
 * exactly that case. This is NOT a node, provider, or path cache: every
 * nonempty registry lookup (including dynamic providers and replacements)
 * goes through Fabric's original map unchanged.
 */
@Mixin(value = LandPathNodeTypesRegistry.class, remap = false)
public abstract class FabricLandPathRegistryLookupMixin {
    @Redirect(method = "getPathNodeTypeProvider",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;", remap = false),
            remap = false, require = 1)
    private static Object crossedNomad$emptyRegistryFastPath(Map<?, ?> providers, Object block) {
        return providers.isEmpty() ? null : providers.get(block);
    }
}
