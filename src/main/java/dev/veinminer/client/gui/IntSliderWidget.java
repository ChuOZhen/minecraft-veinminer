package dev.veinminer.client.gui;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

/**
 * 整数滑块（自研，不使用 Cloth Config）。
 *
 * <p>只依赖 {@link AbstractSliderButton} 这一个原版基类；若 26.3 调整了它的构造签名，
 * 这里是整个界面中唯一需要跟着改的一处（编译器会直接指出）。</p>
 */
public class IntSliderWidget extends AbstractSliderButton {

    private final String messageKey;
    private final int min;
    private final int max;
    private final int step;
    private final IntConsumer onChange;
    private final boolean zeroMeansUnlimited;

    private int currentValue;

    public IntSliderWidget(int x, int y, int width, int height,
                           String messageKey, int min, int max, int step,
                           int initial, boolean zeroMeansUnlimited, IntConsumer onChange) {
        super(x, y, width, height, Component.empty(), toSliderValue(initial, min, max));
        this.messageKey = messageKey;
        this.min = min;
        this.max = max;
        this.step = Math.max(1, step);
        this.zeroMeansUnlimited = zeroMeansUnlimited;
        this.onChange = onChange;
        this.currentValue = Mth.clamp(initial, min, max);
        updateMessage();
    }

    private static double toSliderValue(int value, int min, int max) {
        if (max <= min) {
            return 0.0D;
        }
        return Mth.clamp((value - min) / (double) (max - min), 0.0D, 1.0D);
    }

    @Override
    protected void updateMessage() {
        if (zeroMeansUnlimited && currentValue == 0) {
            setMessage(Component.translatable(messageKey.replace(".value", ".unlimited")));
            return;
        }
        setMessage(Component.translatable(messageKey, currentValue));
    }

    @Override
    protected void applyValue() {
        double raw = min + this.value * (max - min);
        int stepped = (int) Math.round((raw - min) / (double) step) * step + min;
        int clamped = Mth.clamp(stepped, min, max);
        if (clamped != currentValue) {
            currentValue = clamped;
            onChange.accept(currentValue);
        }
        updateMessage();
    }

    public int currentValue() {
        return currentValue;
    }
}
