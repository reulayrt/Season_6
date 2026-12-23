package net.season6.dragons.mixin.client;

import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.season6.dragons.client.Titles;

/**
 * Titles that fit (1.22.0): vanilla draws the title at 4x and the subtitle at 2x however wide they are, so a long one ran off
 * both edges of the screen. Each is shrunk to fit the screen's width (any title, ours or not, only when it doesn't fit),
 * and the dragon fights' own titles ({@link Titles#isOurs}) are drawn smaller to begin with.
 */
@Mixin(Hud.class)
abstract class HudTitleMixin {
	@Shadow private Component title;
	@Shadow private Component subtitle;

	@WrapOperation(method = "extractTitle", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;scale(FF)Lorg/joml/Matrix3x2f;", ordinal = 0))
	private Matrix3x2f dragons$fitTitle(Matrix3x2fStack pose, float x, float y, Operation<Matrix3x2f> op, @Local(argsOnly = true) GuiGraphicsExtractor g) {
		float s = Titles.scale(Minecraft.getInstance().font, title, x, Titles.isOurs(title) ? Titles.TITLE : x, g.guiWidth());
		return op.call(pose, s, s);
	}

	@WrapOperation(method = "extractTitle", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;scale(FF)Lorg/joml/Matrix3x2f;", ordinal = 1))
	private Matrix3x2f dragons$fitSubtitle(Matrix3x2fStack pose, float x, float y, Operation<Matrix3x2f> op, @Local(argsOnly = true) GuiGraphicsExtractor g) {
		float s = Titles.scale(Minecraft.getInstance().font, subtitle, x, Titles.isOurs(title) || Titles.isOurs(subtitle) ? Titles.SUBTITLE : x, g.guiWidth());
		return op.call(pose, s, s);
	}
}
