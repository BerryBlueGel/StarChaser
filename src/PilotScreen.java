package swordpilot;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

final class PilotScreen extends Screen {
    private static final net.minecraft.resources.Identifier ICON =
            net.minecraft.resources.Identifier.parse("swordpilot:textures/gui/star_chaser.png");
    private final SwordPilot pilot;
    private int x, y;
    private int bindingLength;
    private int captured = -1;
    private SwordPilot.Mode selected;
    private String error = "";

    PilotScreen(SwordPilot pilot) {
        super(Component.literal("知更 · 逐星"));
        this.pilot = pilot;
        selected = pilot.mode;
    }

    @Override
    protected void init() {
        x = (width - 222) / 2;
        y = (height - 150) / 2;
        var sword = new DarkButton(x + 14, y + 34, 94, 26, "剑斗", button -> select(SwordPilot.Mode.SWORD), false);
        var mace = new DarkButton(x + 114, y + 34, 94, 26, "烟花鞘翅锤", button -> select(SwordPilot.Mode.ELYTRA_MACE), false);
        sword.setSelected(() -> selected == SwordPilot.Mode.SWORD);
        mace.setSelected(() -> selected == SwordPilot.Mode.ELYTRA_MACE);
        addRenderableWidget(sword);
        addRenderableWidget(mace);
        addRenderableWidget(new DarkButton(x + 14, y + 78, 94, 19, "绑定单键", button -> capture(1), false));
        addRenderableWidget(new DarkButton(x + 114, y + 78, 94, 19, "绑定组合键", button -> capture(2), false));
        addRenderableWidget(new DarkButton(x + 14, y + 116, 94, 23, "开始",
                button -> pilot.start(Minecraft.getInstance(), selected), true));
        addRenderableWidget(new DarkButton(x + 114, y + 116, 94, 23, "重锤扫荡", button -> {
            var mc = Minecraft.getInstance();
            pilot.start(mc, SwordPilot.Mode.ELYTRA_MACE);
            pilot.filterMenu(mc);
        }, false));
    }

    private void select(SwordPilot.Mode mode) {
        selected = mode;
    }

    private void capture(int count) {
        bindingLength = count;
        captured = -1;
        error = "";
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (bindingLength == 0) return super.keyPressed(event);
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            capture(0);
        } else if (key > 0 && (bindingLength == 1 || captured >= 0 && captured != key)) {
            boolean saved = bindingLength == 1 ? pilot.bind(key, -1) : pilot.bind(captured, key);
            capture(0);
            if (!saved) error = "保存失败，原按键仍可用";
        } else if (key > 0 && captured < 0) {
            captured = key;
        }
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x84000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(x, y, x + 222, y + 150, 0xFA111325, 0xFC0D0D18);
        graphics.fill(x+1,y+1,x+111,y+2,0xFF73EBFF);
        graphics.fill(x+111,y+1,x+221,y+2,0xFFFFC773);
        graphics.outline(x, y, 222, 150, 0xFF414056);
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, ICON,
                x + 14, y + 7, 0, 0, 20, 20, 128, 128, 128, 128, 0xFFFFFFFF);
        graphics.text(font, title, x + 40, y + 13, 0xFFF4F2FF);
        graphics.text(font, "星 潮   /   经典", x + 141, y + 13, 0xFF9AE9FF);
        graphics.text(font, "菜单按键  " + pilot.bindingLabel(), x + 14, y + 66, 0xFFC8C4D7);
        String hint = bindingLength == 0 ? (error.isEmpty() ? "开始后左键选敌   ·   重锤模式按 Z 扫荡" : error)
                : captured == -1 ? "按下" + (bindingLength == 1 ? "新按键" : "第一个键") + "  ·  Esc 取消"
                : keyName(captured) + " 已记录，按下第二个键";
        graphics.text(font, hint, x + 14, y + 103, error.isEmpty() ? 0xFFE2D8FD : 0xFFFFB0A9);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private static String keyName(int key) {
        return SwordPilot.keyName(key);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class DarkButton extends Button {
        private final boolean primary;
        private java.util.function.BooleanSupplier selected = () -> false;

        DarkButton(int x, int y, int width, int height, String label, OnPress action, boolean primary) {
            super(x, y, width, height, Component.literal(label), action, DEFAULT_NARRATION);
            this.primary = primary;
        }

        void setSelected(java.util.function.BooleanSupplier selected) {
            this.selected = selected;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            boolean over = isHoveredOrFocused();
            boolean highlighted = primary || selected.getAsBoolean();
            int fill = highlighted ? (over ? 0xFF406688 : 0xFF294663) : (over ? 0xFF34313F : 0xFF222128);
            graphics.fill(x, y, x + getWidth(), y + getHeight(), fill);
            graphics.outline(x, y, getWidth(), getHeight(), over ? 0xFF9BECFF : highlighted ? 0xFF68C9EA : 0xFF514968);
            graphics.centeredText(Minecraft.getInstance().font, getMessage(), x + getWidth() / 2,
                    y + (getHeight() - 8) / 2, 0xFFF8F4FF);
        }
    }
}
