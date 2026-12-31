package de.taschenhandy.mixin;

import de.taschenhandy.Others;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Arme anheben, wenn ein Spieler sein Handy haelt. */
@Mixin(PlayerModel.class)
public class PoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void taschenhandy$pose(AvatarRenderState state, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(state.id) instanceof Player holder)) return;
        int mode = Others.mode(holder);
        if (mode == Others.NONE) return;
        PlayerModel model = (PlayerModel) (Object) this;
        if (mode == Others.SELFIE) {
            model.rightArm.xRot = -1.25f + model.head.xRot;
            model.rightArm.yRot = 0.35f + model.head.yRot;
            model.rightArm.zRot = 0;
        } else if (mode == Others.CAMERA) {
            model.rightArm.xRot = model.leftArm.xRot = -1.45f + model.head.xRot;
            model.rightArm.yRot = -0.45f + model.head.yRot;
            model.leftArm.yRot = 0.45f + model.head.yRot;
            model.rightArm.zRot = model.leftArm.zRot = 0;
        } else {
            boolean left = holder.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            var arm = left ? model.leftArm : model.rightArm;
            arm.xRot = -1.0f;
            arm.yRot = left ? 0.45f : -0.45f; // Hand vor die Brust
            arm.zRot = 0;
            model.head.xRot = 0.5f; // Kopf zum Bildschirm senken
            model.head.yRot = left ? -0.1f : 0.1f;
        }
    }
}
