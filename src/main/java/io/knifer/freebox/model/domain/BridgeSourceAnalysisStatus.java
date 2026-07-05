package io.knifer.freebox.model.domain;

/**
 * TVBox配置在FreeBox Plus中的可用形态。
 *
 * @author Codex
 */
public enum BridgeSourceAnalysisStatus {

    /**
     * 可以作为PC端猫影视/TVBox源直接导入。
     */
    PC_DIRECT,
    /**
     * 需要安卓端执行Spider，桌面端通过配对桥接播放。
     */
    ANDROID_BRIDGE_REQUIRED,
    /**
     * 配置无法解析或没有可用内容。
     */
    INVALID
}
