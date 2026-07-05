package io.knifer.freebox.model.domain;

import cn.hutool.crypto.digest.DigestUtil;
import io.github.filelize.Filelize;
import io.github.filelize.FilelizeType;
import io.github.filelize.Id;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 需要安卓端配对桥接的源配置档案。
 *
 * @author Codex
 */
@Data
@Filelize(name = "bridge_source_profile", type = FilelizeType.MULTIPLE_FILES, directory = "bridge_source_profile")
public class BridgeSourceProfile implements Savable {

    @Id
    private String id;

    private String name;

    private String configUrl;

    private BridgeSourceAnalysisStatus status;

    private List<String> diagnostics;

    private String lastCheckedAt;

    public static BridgeSourceProfile of(BridgeSourceAnalysisResult result) {
        BridgeSourceProfile profile = new BridgeSourceProfile();

        profile.id = DigestUtil.md5Hex(result.getConfigUrl());
        profile.name = result.getName();
        profile.configUrl = result.getConfigUrl();
        profile.status = result.getStatus();
        profile.diagnostics = result.getDiagnostics();
        profile.lastCheckedAt = LocalDateTime.now().toString();

        return profile;
    }
}
