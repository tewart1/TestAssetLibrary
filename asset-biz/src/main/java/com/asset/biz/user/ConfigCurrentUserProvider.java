package com.asset.biz.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 显式的单用户桩：从 application.yml 的 app.current-user 读取。
 * 不从请求头取用户 id——header 可伪造，会使归属语义虚假。
 */
@Component
public class ConfigCurrentUserProvider implements CurrentUserProvider {

    private final Long userId;
    private final String userName;

    /** 启动时从 app.current-user 注入固定值，运行期不变 */
    public ConfigCurrentUserProvider(@Value("${app.current-user.id}") Long userId,
                                     @Value("${app.current-user.name}") String userName) {
        this.userId = userId;
        this.userName = userName;
    }

    /** 配置写死的单用户 id，不读请求头（header 可伪造） */
    @Override
    public Long getUserId() {
        return userId;
    }

    /** 配置写死的单用户显示名 */
    @Override
    public String getUserName() {
        return userName;
    }
}
