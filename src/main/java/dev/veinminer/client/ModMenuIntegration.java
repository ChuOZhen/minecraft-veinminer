package dev.veinminer.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.veinminer.client.gui.VeinMinerConfigScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * ModMenu 集成：在模组列表中提供「配置」按钮。
 *
 * <p>依赖说明（PROMPT.md 第六节要求说明第三方依赖的理由与兼容性依据）：
 * ModMenu 是 Fabric 生态里模组配置界面的<b>事实标准入口</b>，Fabric 本身不提供配置界面 API。
 * 这里只以 {@code modCompileOnly} 引入——未安装 ModMenu 的玩家依然可以正常使用模组，
 * 只是少了模组列表里的入口（仍可用客户端命令 {@code /veinminer} 打开同一界面）。</p>
 *
 * <p>配置界面本身是自研的轻量 Screen（{@link VeinMinerConfigScreen}），
 * <b>没有</b>引入 Cloth Config，避免为一个界面引入额外运行时依赖。</p>
 */
@Environment(EnvType.CLIENT)
public class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return VeinMinerConfigScreen::new;
    }
}
