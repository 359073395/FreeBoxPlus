package io.knifer.freebox.model.domain;

import lombok.Data;

import java.util.List;

/**
 * TVBox配置分析结果。
 *
 * @author Codex
 */
@Data
public class BridgeSourceAnalysisResult {

    private BridgeSourceAnalysisStatus status;

    private String name;

    private String configUrl;

    private String resolvedSpiderUrl;

    private List<String> diagnostics;

    public boolean isPcDirect() {
        return status == BridgeSourceAnalysisStatus.PC_DIRECT;
    }

    public boolean isAndroidBridgeRequired() {
        return status == BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED;
    }

    public boolean isInvalid() {
        return status == BridgeSourceAnalysisStatus.INVALID;
    }
}
