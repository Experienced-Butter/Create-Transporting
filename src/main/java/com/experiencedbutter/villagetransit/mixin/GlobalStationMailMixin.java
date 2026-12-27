package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.freight.service.VillageMailboxService;
import com.simibubi.create.content.trains.station.GlobalStation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Injects village mailbox queue/settlement around Create's native station mail transfer. */
@Mixin(GlobalStation.class)
public class GlobalStationMailMixin {

    @Inject(method = "runMailTransfer", at = @At("HEAD"))
    private void cvtransit$beforeMailTransfer(CallbackInfo ci) {
        VillageMailboxService.beforeMailTransfer((GlobalStation) (Object) this);
    }

    @Inject(method = "runMailTransfer", at = @At("TAIL"))
    private void cvtransit$afterMailTransfer(CallbackInfo ci) {
        VillageMailboxService.afterMailTransfer((GlobalStation) (Object) this);
    }
}
