package site.minevex.client.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexAccountScreen;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(MultiplayerScreen.class)
public abstract class MultiplayerScreenMixin extends Screen {
    @Shadow
    private ServerList serverList;

    @Shadow
    protected MultiplayerServerListWidget serverListWidget;

    @Unique
    private ButtonWidget minevex$switchAccountBtn;

    @Unique
    private static final String[][] PINNED_SERVERS = new String[][]{
            {"MinevexSMP", "mc.minevex.site"},
            {"YonexSMP", "yonexsmp.atbp.cc"}
    };

    protected MultiplayerScreenMixin(Text title) {
        super(title);
    }

    @Unique
    private void minevex$ensurePinnedServers() {
        if (this.serverList == null) return;
        boolean changed = false;
        for (int p = PINNED_SERVERS.length - 1; p >= 0; p--) {
            String name = PINNED_SERVERS[p][0];
            String addr = PINNED_SERVERS[p][1];
            boolean found = false;
            for (int i = 0; i < this.serverList.size(); i++) {
                ServerInfo info = this.serverList.get(i);
                if (info != null && info.address != null && info.address.trim().equalsIgnoreCase(addr)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                ServerInfo info = new ServerInfo(name, addr, ServerInfo.ServerType.OTHER);
                this.serverList.add(info, false);
                // Move newly added pinned server to the top of the list
                for (int idx = this.serverList.size() - 1; idx > 0; idx--) {
                    this.serverList.swapEntries(idx, idx - 1);
                }
                changed = true;
            }
        }
        if (changed) {
            this.serverList.saveFile();
            if (this.serverListWidget != null) {
                this.serverListWidget.setServers(this.serverList);
            }
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addAccountSwitchButton(CallbackInfo ci) {
        minevex$ensurePinnedServers();
        this.minevex$switchAccountBtn = ButtonWidget.builder(
                Text.literal("Switch Account"),
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexAccountScreen(this));
                    }
                }
        ).dimensions(this.width - 114, 6, 104, 20).build();
        this.addDrawableChild(this.minevex$switchAccountBtn);

        this.addDrawable((ctx, mouseX, mouseY, delta) -> {
            if (!MinevexClientMod.CONFIG.minevexGuiTheme) return;
            ctx.fill(0, 0, this.width, 2, 0xFF8B5CF6);
            MinevexUiDraw.drawMiniEmblem(ctx, 10, 10, 2);
            if (this.textRenderer != null && this.client != null && this.client.getSession() != null) {
                String user = this.client.getSession().getUsername();
                ctx.drawTextWithShadow(this.textRenderer, user, 30, 12, 0xFFCBD5E1);
            }
        });
    }

    @Inject(method = "refreshWidgetPositions", at = @At("TAIL"))
    private void minevex$repositionSwitchBtn(CallbackInfo ci) {
        if (this.minevex$switchAccountBtn != null) {
            this.minevex$switchAccountBtn.setPosition(this.width - 114, 6);
        }
    }
}
