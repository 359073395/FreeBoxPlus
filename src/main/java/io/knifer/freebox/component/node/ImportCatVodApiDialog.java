package io.knifer.freebox.component.node;

import cn.hutool.core.io.FileUtil;
import com.google.common.base.Charsets;
import com.google.gson.JsonSyntaxException;
import io.knifer.freebox.constant.BaseValues;
import io.knifer.freebox.constant.ClientType;
import io.knifer.freebox.constant.I18nKeys;
import io.knifer.freebox.helper.ClipboardHelper;
import io.knifer.freebox.helper.ConfigHelper;
import io.knifer.freebox.helper.I18nHelper;
import io.knifer.freebox.helper.ToastHelper;
import io.knifer.freebox.model.domain.BridgeSourceAnalysisResult;
import io.knifer.freebox.model.domain.BridgeSourceProfile;
import io.knifer.freebox.model.domain.ClientInfo;
import io.knifer.freebox.model.domain.FreeBoxApiConfig;
import io.knifer.freebox.service.BridgeSourceAnalyzer;
import io.knifer.freebox.service.FutureWaitingService;
import io.knifer.freebox.util.CollectionUtil;
import io.knifer.freebox.util.HttpUtil;
import io.knifer.freebox.util.catvod.ApiConfigUtil;
import io.knifer.freebox.util.json.GsonUtil;
import javafx.concurrent.Service;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 导入猫影视规则对话框
 *
 * @author Knifer
 */
@Slf4j
public class ImportCatVodApiDialog extends ImportUrlApiDialog {

    private final BridgeSourceAnalyzer bridgeSourceAnalyzer = new BridgeSourceAnalyzer();

    public ImportCatVodApiDialog(Consumer<ClientInfo> onAction, Consumer<BridgeSourceProfile> onBridgeAction) {
        super();
        DialogPane dialogPane = getDialogPane();
        Text warningText = new Text(I18nHelper.get(I18nKeys.HOME_IMPORT_API_INPUT_PLACEHOLDER_WARNING));
        VBox contentVBox;

        warningText.setFill(Paint.valueOf(Color.RED.toString()));
        contentVBox = (VBox) dialogPane.getContent();
        contentVBox.getChildren().add(new TextFlow(warningText));
        super.onImport = url -> {
            Service<String> service;

            if (url.startsWith("http")) {
                super.loadingProperty.set(true);
                service = new FutureWaitingService<>(HttpUtil.getAsync(
                        url, BaseValues.FETCH_CAT_VOD_API_CONFIG_HTTP_HEADERS
                ));
                service.setOnSucceeded(
                        ignored -> dealWithApiConfig(
                                ApiConfigUtil.parseApiConfigJson(StringUtils.trim(service.getValue())),
                                url,
                                onAction,
                                onBridgeAction
                        )
                );
                service.start();
            } else if (url.startsWith("file:///")) {
                dealWithApiConfig(
                        ApiConfigUtil.parseApiConfigJson(FileUtil.readString(url, Charsets.UTF_8)),
                        url,
                        onAction,
                        onBridgeAction
                );
            }
        };
    }

    private void dealWithApiConfig(
            String jsonVal,
            String url,
            Consumer<ClientInfo> onAction,
            Consumer<BridgeSourceProfile> onBridgeAction
    ) {
        FreeBoxApiConfig apiConfig;
        BridgeSourceAnalysisResult analysisResult;
        BridgeSourceProfile bridgeSourceProfile;

        try {
            apiConfig = GsonUtil.fromJson(jsonVal, FreeBoxApiConfig.class);
        } catch (JsonSyntaxException e) {
            ToastHelper.showErrorI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_GET_CONFIG_FAILED);
            super.loadingProperty.set(false);

            return;
        }
        if (apiConfig == null) {
            ToastHelper.showErrorI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_GET_CONFIG_FAILED);
            super.loadingProperty.set(false);

            return;
        }
        apiConfig.setUrl(url);
        log.info("apiConfig: {}", apiConfig);
        if (CollectionUtil.isEmpty(apiConfig.getSites()) && CollectionUtil.isEmpty(apiConfig.getLives())) {
            ToastHelper.showErrorI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_NO_AVAILABLE_SITE);
            super.loadingProperty.set(false);

            return;
        }
        analysisResult = bridgeSourceAnalyzer.analyze(url, apiConfig);
        if (analysisResult.isInvalid()) {
            showInvalidConfig(analysisResult);
            super.loadingProperty.set(false);

            return;
        }
        if (analysisResult.isAndroidBridgeRequired()) {
            bridgeSourceProfile = BridgeSourceProfile.of(analysisResult);
            onBridgeAction.accept(bridgeSourceProfile);
            showBridgeGuide(bridgeSourceProfile);
            super.loadingProperty.set(false);
            setResult(BaseValues.SUCCESS_STR);
            close();

            return;
        }
        super.loadingProperty.set(false);
        close();
        onAction.accept(ClientInfo.of(url, ClientType.CATVOD_SPIDER));
        setResult(BaseValues.SUCCESS_STR);
    }

    public static void showBridgeGuide(BridgeSourceProfile profile) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        ButtonType copyUrlButtonType = new ButtonType(I18nHelper.get(I18nKeys.BRIDGE_SOURCE_COPY_URL));
        Optional<ButtonType> result;
        String diagnostics = profile.getDiagnostics()
                .stream()
                .map(d -> "- " + d)
                .collect(Collectors.joining("\n"));

        alert.setTitle(I18nHelper.get(I18nKeys.BRIDGE_SOURCE_GUIDE_TITLE));
        alert.setHeaderText(I18nHelper.get(I18nKeys.BRIDGE_SOURCE_GUIDE_HEADER));
        alert.setContentText(String.format(
                I18nHelper.get(I18nKeys.BRIDGE_SOURCE_GUIDE_CONTENT),
                profile.getConfigUrl(),
                ConfigHelper.getServiceIPv4(),
                ConfigHelper.getWsPort(),
                diagnostics
        ));
        alert.getButtonTypes().setAll(copyUrlButtonType, ButtonType.OK);
        result = alert.showAndWait();
        if (result.isPresent() && result.get() == copyUrlButtonType) {
            ClipboardHelper.setContent(profile.getConfigUrl());
            ToastHelper.showInfoI18n(I18nKeys.COMMON_MESSAGE_COPY_SUCCEED);
        }
    }

    private void showInvalidConfig(BridgeSourceAnalysisResult analysisResult) {
        Alert alert = new Alert(Alert.AlertType.ERROR);

        alert.setTitle(I18nHelper.get(I18nKeys.ERROR));
        alert.setHeaderText(I18nHelper.get(I18nKeys.HOME_IMPORT_API_MESSAGE_GET_CONFIG_FAILED));
        alert.setContentText(String.join("\n", analysisResult.getDiagnostics()));
        alert.show();
    }
}
