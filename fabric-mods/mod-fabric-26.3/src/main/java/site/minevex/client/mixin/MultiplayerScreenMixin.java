package site.minevex.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexAccountScreen;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(JoinMultiplayerScreen.class)
public abstract class MultiplayerScreenMixin extends Screen {
    @Shadow
    private ServerList servers;

    @Shadow
    protected ServerSelectionList serverSelectionList;

    @Unique
    private Button minevex$switchAccountBtn;

    @Unique
    private static final String[][] PINNED_SERVERS = new String[][]{
            {"MinevexSMP", "mc.minevex.site"},
            {"YonexSMP", "yonexsmp.atbp.cc"}
    };

    protected MultiplayerScreenMixin(Component title) {
        super(title);
    }

    @Unique
    private void minevex$ensurePinnedServers() {
        if (this.servers == null) return;
        boolean changed = false;
        for (int p = PINNED_SERVERS.length - 1; p >= 0; p--) {
            String name = PINNED_SERVERS[p][0];
            String addr = PINNED_SERVERS[p][1];
            boolean found = false;
            for (int i = 0; i < this.servers.size(); i++) {
                ServerData info = this.servers.get(i);
                if (info != null && info.ip != null && info.ip.trim().equalsIgnoreCase(addr)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                ServerData info = new ServerData(name, addr, ServerData.Type.OTHER);
                this.servers.add(info, false);
                for (int idx = this.servers.size() - 1; idx > 0; idx--) {
                    this.servers.swap(idx, idx - 1);
                }
                changed = true;
            }
        }
        if (changed) {
            this.servers.save();
            if (this.serverSelectionList != null) {
                this.serverSelectionList.updateOnlineServers(this.servers);
            }
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addAccountSwitchButton(CallbackInfo ci) {
        minevex$ensurePinnedServers();
        this.minevex$switchAccountBtn = Button.builder(
                Component.literal("Switch Account"),
                btn -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MinevexAccountScreen(this));
                    }
                }
        ).bounds(this.width - 114, 6, 104, 20).build();
        this.addRenderableWidget(this.minevex$switchAccountBtn);

        this.addRenderableOnly((ctx, mouseX, mouseY, delta) -> {
            if (!MinevexClientMod.CONFIG.minevexGuiTheme) return;
            ctx.fill(0, 0, this.width, 2, 0xFF8B5CF6);
            MinevexUiDraw.drawMiniEmblem(ctx, 10, 10, 2);
            if (this.font != null && this.minecraft != null && this.minecraft.getUser() != null) {
                String user = this.minecraft.getUser().getName();
                ctx.text(this.font, user, 30, 12, 0xFFCBD5E1);
            }
        });
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void minevex$repositionSwitchBtn(CallbackInfo ci) {
        if (this.minevex$switchAccountBtn != null) {
            this.minevex$switchAccountBtn.setPosition(this.width - 114, 6);
        }
    }
}
