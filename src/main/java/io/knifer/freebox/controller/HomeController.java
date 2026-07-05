package io.knifer.freebox.controller;

import io.knifer.freebox.component.node.IPInfoPopOver;
import io.knifer.freebox.component.node.ImportCatVodApiDialog;
import io.knifer.freebox.component.node.ImportSingleLiveApiDialog;
import io.knifer.freebox.component.node.ImportUrlApiDialog;
import io.knifer.freebox.component.router.Router;
import io.knifer.freebox.constant.*;
import io.knifer.freebox.context.Context;
import io.knifer.freebox.controller.dialog.LicenseDialogController;
import io.knifer.freebox.controller.dialog.UpgradeDialogController;
import io.knifer.freebox.handler.PlayerCheckHandler;
import io.knifer.freebox.helper.*;
import io.knifer.freebox.model.bo.UpgradeCheckResultBO;
import io.knifer.freebox.model.domain.*;
import io.knifer.freebox.net.http.server.FreeBoxHttpServerHolder;
import io.knifer.freebox.net.websocket.core.ClientManager;
import io.knifer.freebox.net.websocket.server.KebSocketServerHolder;
import io.knifer.freebox.service.BridgeSourceAnalyzer;
import io.knifer.freebox.service.FutureWaitingService;
import io.knifer.freebox.service.LoadNetworkInterfaceDataService;
import io.knifer.freebox.service.UpgradeCheckService;
import io.knifer.freebox.util.CollectionUtil;
import io.knifer.freebox.util.FXMLUtil;
import io.knifer.freebox.util.HttpUtil;
import io.knifer.freebox.util.catvod.ApiConfigUtil;
import io.knifer.freebox.util.json.GsonUtil;
import jakarta.inject.Inject;
import com.google.gson.JsonSyntaxException;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ObservableList;
import javafx.concurrent.Service;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.text.Text;
import javafx.stage.Modality;
import javafx.stage.Stage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.controlsfx.control.PopOver;
import org.controlsfx.dialog.CommandLinksDialog;

import java.net.NetworkInterface;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @__(@Inject))
public class HomeController {

    @FXML
    private BorderPane root;
    @FXML
    private ProgressIndicator initProgressIndicator;
    @FXML
    private Button settingsBtn;
    @FXML
    private Text settingsInfoText;
    @FXML
    public Text serviceNotStartWarningText;
    @FXML
    private HBox showIpPromptHBox;
    @FXML
    private HBox playerHBox;
    @FXML
    private Label playerNotFoundLabel;
    @FXML
    private Label versionInfoLabel;
    @FXML
    private ListView<ClientInfo> clientListView;
    @FXML
    private Button vodButton;
    @FXML
    private Button liveButton;
    @FXML
    private Button sourceAuditButton;

    private PopOver ipInfoPopOver;

    private final ClientManager clientManager;
    private final Router router;
    private final Context context;
    private final FreeBoxHttpServerHolder httpServer;
    private final KebSocketServerHolder wsServer;
    private final BridgeSourceAnalyzer bridgeSourceAnalyzer = new BridgeSourceAnalyzer();

    private final BooleanProperty allowVodOpProperty = new SimpleBooleanProperty(false);
    private final BooleanProperty allowLiveOpProperty = new SimpleBooleanProperty(false);
    private final BooleanProperty allowSourceAuditOpProperty = new SimpleBooleanProperty(false);
    private final BooleanProperty selectedBridgeSourceProperty = new SimpleBooleanProperty(false);
    private final BooleanProperty selectedRemoteVodSourceProperty = new SimpleBooleanProperty(false);

    @FXML
    private void initialize() {
        ObservableList<ClientInfo> clientItems = clientListView.getItems();

        checkPlayerInstalledAndUpdateUI();
        vodButton.disableProperty().bind(
                allowVodOpProperty.not()
                        .or(serviceNotStartWarningText.visibleProperty().and(selectedRemoteVodSourceProperty))
        );
        liveButton.disableProperty().bind(allowLiveOpProperty.not().or(serviceNotStartWarningText.visibleProperty()));
        sourceAuditButton.disableProperty().bind(allowSourceAuditOpProperty.not().or(serviceNotStartWarningText.visibleProperty()));
        clientListView.getSelectionModel()
                .selectedItemProperty()
                .addListener((ob, oldVal, newVal) -> {
                    // 选择不同的源时，根据源类型的不同，确定各功能按钮的可用性
                    ClientType clientType;

                    if (newVal == null || (clientType = newVal.getClientType()) == null) {
                        allowVodOpProperty.set(false);
                        allowLiveOpProperty.set(false);
                        allowSourceAuditOpProperty.set(false);
                        selectedBridgeSourceProperty.set(false);
                        selectedRemoteVodSourceProperty.set(false);

                        return;
                    }
                    selectedBridgeSourceProperty.set(clientType == ClientType.ANDROID_BRIDGE);
                    selectedRemoteVodSourceProperty.set(clientType == ClientType.TVBOX_K);
                    switch (clientType) {
                        case CATVOD_SPIDER:
                        case TVBOX_K:
                            allowVodOpProperty.set(true);
                            allowLiveOpProperty.set(true);
                            allowSourceAuditOpProperty.set(true);
                            break;
                        case SINGLE_LIVE:
                            allowVodOpProperty.set(false);
                            allowLiveOpProperty.set(true);
                            allowSourceAuditOpProperty.set(false);
                            break;
                        case ANDROID_BRIDGE:
                            allowVodOpProperty.set(true);
                            allowLiveOpProperty.set(false);
                            allowSourceAuditOpProperty.set(false);
                            break;
                    }
                });
        showIpPromptHBox.visibleProperty().bind(settingsInfoText.textProperty().isNotEmpty());
        showIpPromptHBox.managedProperty().bind(showIpPromptHBox.visibleProperty());
        ipInfoPopOver = new IPInfoPopOver();
        context.registerEventListener(AppEvents.APP_INITIALIZED, evt -> {
            refreshServiceStatusInfo();
            StorageHelper.findAll(ClientInfo.class)
                    .values()
                    .stream()
                    .filter(c -> {
                        ClientType clientType = c.getClientType();

                        return clientType == ClientType.CATVOD_SPIDER || clientType == ClientType.SINGLE_LIVE;
                    })
                    .forEach(clientInfo -> {
                        clientManager.register(clientInfo);
                        clientItems.add(clientInfo);
                    });
            StorageHelper.findAll(BridgeSourceProfile.class)
                    .values()
                    .stream()
                    .map(ClientInfo::of)
                    .forEach(clientItems::add);
            if (!clientItems.isEmpty()) {
                clientListView.getSelectionModel().selectFirst();
            }
            versionInfoLabel.setText(String.format(
                    I18nHelper.get(I18nKeys.HOME_VERSION_INFO),
                    ConfigHelper.getAppVersion()
            ));
            // 展示许可协议
            openLicenseDialogIfNeeded();
            // 自动检查更新
            openUpgradeDialogIfNeeded();
            initProgressIndicator.setVisible(false);
            settingsBtn.setDisable(false);
            root.setDisable(false);
        });
        context.registerEventListener(
                AppEvents.SETTINGS_SAVED, ignored -> checkPlayerInstalledAndUpdateUI()
        );
        context.registerEventListener(
                AppEvents.WsServerStartedEvent.class, evt -> refreshServiceStatusInfo()
        );
        context.registerEventListener(
                AppEvents.HttpServerStartedEvent.class, evt -> refreshServiceStatusInfo()
        );
        context.registerEventListener(AppEvents.ClientRegisteredEvent.class, evt -> {
            MultipleSelectionModel<ClientInfo> model = clientListView.getSelectionModel();
            ClientInfo clientInfo = evt.clientInfo();
            ClientInfo oldClientInfo;

            clientItems.removeIf(c -> c.getId().equals(clientInfo.getId()));
            clientItems.add(clientInfo);
            oldClientInfo = clientManager.getCurrentClientImmediately();
            if (
                    oldClientInfo != null &&
                    oldClientInfo.getId().equals(clientInfo.getId())
            ) {
                clientManager.updateCurrentClient(clientInfo);
            }
            if (model.getSelectedItem() == null) {
                model.select(clientInfo);
            }
        });
        context.registerEventListener(AppEvents.ClientUnregisteredEvent.class, evt -> {
            MultipleSelectionModel<ClientInfo> model = clientListView.getSelectionModel();

            clientItems.remove(evt.clientInfo());
            if (model.getSelectedItem() == null && !clientItems.isEmpty()) {
                model.selectFirst();
            }
        });
    }

    private void checkPlayerInstalledAndUpdateUI() {
        boolean playerNotFound = !PlayerCheckHandler.select().handle();

        playerHBox.setVisible(playerNotFound);
        playerHBox.setManaged(playerNotFound);
        playerNotFoundLabel.setText(I18nHelper.getFormatted(
                I18nKeys.HOME_PLAYER_NOT_FOUND, ConfigHelper.getPlayerType().getName()
        ));
    }

    private void openLicenseDialogIfNeeded() {
        Pair<Stage, LicenseDialogController> stageAndController;

        if (BooleanUtils.isFalse(ConfigHelper.getShowLicense())) {

            return;
        }
        stageAndController = FXMLUtil.loadDialog(Views.LICENSE_DIALOG);
        stageAndController.getLeft().showAndWait();
    }

    private void openUpgradeDialogIfNeeded() {
        Service<UpgradeCheckResultBO> service;

        if (!BooleanUtils.toBoolean(ConfigHelper.getAutoCheckUpgrade())) {

            return;
        }
        service = new UpgradeCheckService();
        service.setOnSucceeded(evt -> {
            UpgradeCheckResultBO result = service.getValue();
            Pair<Stage, UpgradeDialogController> stageAndController;

            if (result == null || !result.isHasNewVersion()) {

                return;
            }
            stageAndController = FXMLUtil.loadDialog(Views.UPGRADE_DIALOG);
            stageAndController.getRight().setData(result);
            stageAndController.getLeft().showAndWait();
        });
        service.start();
    }

    @FXML
    private void onSettingsBtnClick() {
        Stage stage = FXMLUtil.load(Views.SETTINGS).getLeft();

        stage.initModality(Modality.WINDOW_MODAL);
        stage.initOwner(WindowHelper.getStage(root));
        stage.setTitle(I18nHelper.get(I18nKeys.SETTINGS));
        stage.showAndWait();
        refreshServiceStatusInfo();
    }

    private void refreshServiceStatusInfo() {
        boolean isHttpServiceRunning = httpServer.isRunning();
        boolean isWsServiceRunning = wsServer.isRunning();
        String httpServiceRunningStatus;
        String httpPort;
        String wsServiceRunningStatus;
        String wsPort;
        String ip;
        LoadNetworkInterfaceDataService service;
        boolean hasServiceNotStarted;

        if (isHttpServiceRunning) {
            httpServiceRunningStatus = I18nHelper.get(I18nKeys.SETTINGS_SERVICE_UP);
            httpPort = ConfigHelper.getHttpPort().toString();
        } else {
            httpServiceRunningStatus = I18nHelper.get(I18nKeys.SETTINGS_SERVICE_DOWN);
            httpPort = "--";
        }
        if (isWsServiceRunning) {
            wsServiceRunningStatus = I18nHelper.get(I18nKeys.SETTINGS_SERVICE_UP);
            wsPort = ConfigHelper.getWsPort().toString();
        } else {
            wsServiceRunningStatus = I18nHelper.get(I18nKeys.SETTINGS_SERVICE_DOWN);
            wsPort = "--";
        }
        ip = ConfigHelper.getServiceIPv4();
        if (BaseValues.ANY_LOCAL_IP.equals(ip)) {
            service = new LoadNetworkInterfaceDataService();
            service.setOnSucceeded(evt -> {
                Collection<Pair<NetworkInterface, String>> value = service.getValue();

                settingsInfoText.setText(String.format(
                        I18nHelper.get(I18nKeys.HOME_SETTINGS_INFO),
                        CollectionUtil.isEmpty(value) ? ip : value.iterator().next().getValue(),
                        httpServiceRunningStatus,
                        httpPort,
                        wsServiceRunningStatus,
                        wsPort
                ));
            });
            service.start();
        } else {
            settingsInfoText.setText(String.format(
                    I18nHelper.get(I18nKeys.HOME_SETTINGS_INFO),
                    ObjectUtils.defaultIfNull(ip, "--"),
                    httpServiceRunningStatus,
                    httpPort,
                    wsServiceRunningStatus,
                    wsPort
            ));
        }
        hasServiceNotStarted = !isHttpServiceRunning || !isWsServiceRunning;
        serviceNotStartWarningText.setVisible(hasServiceNotStarted);
        serviceNotStartWarningText.setManaged(hasServiceNotStarted);
    }

    @FXML
    public void onFreeBoxRepositoryHyperLinkClick() {
        HostServiceHelper.showDocument(BaseValues.REPOSITORY_URL);
    }

    @FXML
    private void onTvBoxKRepositoryHyperLinkClick() {
        HostServiceHelper.showDocument(BaseValues.TV_BOX_K_REPOSITORY_URL);
    }

    @FXML
    private void onExitBtnClick(ActionEvent event) {
        WindowHelper.close(event);
    }

    @FXML
    private void onVodBtnAction() {
        ClientInfo clientInfo;

        clientInfo = clientListView.getSelectionModel().getSelectedItem();
        if (clientInfo == null) {
            return;
        }
        if (clientInfo.getClientType() == ClientType.ANDROID_BRIDGE) {
            openBridgeSource(clientInfo);

            return;
        }
        if (!PlayerCheckHandler.select().handle()) {
            ToastHelper.showErrorAlert(
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND_TITLE,
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND,
                    evt -> {}
            );

            return;
        }
        log.info("open client [{}]", clientInfo.getName());
        openVodClient(clientInfo);
    }

    private void openBridgeSource(ClientInfo bridgeClientInfo) {
        List<ClientInfo> androidClients = clientListView.getItems()
                .stream()
                .filter(clientInfo -> clientInfo.getClientType() == ClientType.TVBOX_K)
                .filter(ClientInfo::isOpen)
                .toList();
        ClientInfo androidClientInfo;

        if (androidClients.isEmpty()) {
            openBridgeSourceAsPcDirectIfPossible(bridgeClientInfo);

            return;
        }
        if (!PlayerCheckHandler.select().handle()) {
            ToastHelper.showErrorAlert(
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND_TITLE,
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND,
                    evt -> {}
            );

            return;
        }
        androidClientInfo = androidClients.size() == 1 ?
                androidClients.get(0) :
                selectAndroidBridgeClient(androidClients);
        if (androidClientInfo == null) {
            return;
        }
        log.info("open bridge source [{}] with android client [{}]", bridgeClientInfo.getName(), androidClientInfo.getName());
        openVodClient(androidClientInfo);
    }

    private void openBridgeSourceAsPcDirectIfPossible(ClientInfo bridgeClientInfo) {
        BridgeSourceProfile profile = StorageHelper.find(bridgeClientInfo.getId(), BridgeSourceProfile.class)
                .orElse(null);
        String configUrl;
        FutureWaitingService<String> service;

        if (profile == null) {
            ToastHelper.showErrorI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_GET_CONFIG_FAILED);

            return;
        }
        if (!PlayerCheckHandler.select().handle()) {
            ToastHelper.showErrorAlert(
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND_TITLE,
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND,
                    evt -> {}
            );

            return;
        }
        configUrl = profile.getConfigUrl();
        if (!StringUtils.startsWithIgnoreCase(configUrl, "http")) {
            openBridgeSourceGuide(bridgeClientInfo);

            return;
        }
        service = new FutureWaitingService<>(HttpUtil.getAsync(
                configUrl,
                BaseValues.FETCH_CAT_VOD_API_CONFIG_HTTP_HEADERS
        ));
        service.setOnSucceeded(evt -> openAnalyzedBridgeSource(bridgeClientInfo, profile, service.getValue()));
        service.start();
    }

    private void openAnalyzedBridgeSource(ClientInfo bridgeClientInfo, BridgeSourceProfile profile, String jsonVal) {
        FreeBoxApiConfig apiConfig;
        BridgeSourceAnalysisResult analysisResult;
        ClientInfo pcClientInfo;

        try {
            apiConfig = GsonUtil.fromJson(
                    ApiConfigUtil.parseApiConfigJson(StringUtils.trimToEmpty(jsonVal)),
                    FreeBoxApiConfig.class
            );
        } catch (JsonSyntaxException e) {
            openBridgeSourceGuide(bridgeClientInfo);

            return;
        }
        analysisResult = bridgeSourceAnalyzer.analyze(profile.getConfigUrl(), apiConfig);
        if (!analysisResult.isInvalid() && !analysisResult.isAndroidBridgeRequired()) {
            pcClientInfo = ClientInfo.of(profile.getConfigUrl(), ClientType.CATVOD_SPIDER);
            StorageHelper.save(pcClientInfo);
            StorageHelper.delete(profile.getId(), BridgeSourceProfile.class);
            clientListView.getItems().removeIf(item -> item.getId().equals(bridgeClientInfo.getId()));
            if (!clientManager.isRegistered(pcClientInfo)) {
                clientManager.register(pcClientInfo);
            }
            clientListView.getItems().add(pcClientInfo);
            clientListView.getSelectionModel().select(pcClientInfo);
            log.info("converted bridge source [{}] to PC direct source", profile.getName());
            openVodClient(pcClientInfo);

            return;
        }
        openBridgeSourceGuide(bridgeClientInfo);
    }

    private ClientInfo selectAndroidBridgeClient(List<ClientInfo> androidClients) {
        ChoiceDialog<ClientInfo> dialog = new ChoiceDialog<>(androidClients.get(0), androidClients);

        dialog.setTitle("选择安卓端");
        dialog.setHeaderText("检测到多个已连接安卓端");
        dialog.setContentText("请选择用于解析该桥接源的安卓设备：");
        WindowHelper.setFontFamily(dialog.getDialogPane(), ConfigHelper.getUsageFontFamily());

        return dialog.showAndWait().orElse(null);
    }

    private void openBridgeSourceGuide(ClientInfo clientInfo) {
        BridgeSourceProfile profile = StorageHelper.find(clientInfo.getId(), BridgeSourceProfile.class)
                .orElse(null);

        if (profile == null) {
            ToastHelper.showErrorI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_GET_CONFIG_FAILED);

            return;
        }
        ImportCatVodApiDialog.showBridgeGuide(profile);
    }

    private void openVodClient(ClientInfo clientInfo) {
        Stage homeStage = WindowHelper.getStage(root);
        Stage tvStage;
        Pair<Stage, TVController> stageAndController;

        clientManager.shutdownConnectingExecutor();
        clientManager.updateCurrentClient(clientInfo);
        stageAndController = FXMLUtil.load(Views.TV);
        tvStage = stageAndController.getLeft();
        router.route(homeStage, tvStage);
    }

    @FXML
    private void onClientListCloseBtnAction() {
        ClientInfo clientInfo = clientListView.getSelectionModel().getSelectedItem();
        String clientId;

        if (clientInfo == null) {
            return;
        }
        clientManager.unregister(clientInfo);
        clientListView.getItems().remove(clientInfo);
        clientId = clientInfo.getId();
        switch (clientInfo.getClientType()) {
            case CATVOD_SPIDER -> {
                StorageHelper.delete(clientId, SourceBeanBlockList.class);
                StorageHelper.delete(clientId, MovieHistory.class);
                StorageHelper.delete(clientId, MovieCollection.class);
                StorageHelper.delete(clientId, ClientTVProperties.class);
                StorageHelper.delete(clientId, ClientLiveProperties.class);
                StorageHelper.delete(clientInfo);
                ToastHelper.showInfoI18n(
                        I18nKeys.HOME_MESSAGE_REMOVE_SPIDER_CONFIG_SUCCEED,
                        clientInfo.getName()
                );
            }
            case SINGLE_LIVE -> {
                StorageHelper.delete(clientInfo);
                StorageHelper.delete(clientId, ClientLiveProperties.class);
                ToastHelper.showInfoI18n(
                        I18nKeys.HOME_MESSAGE_REMOVE_SPIDER_CONFIG_SUCCEED,
                        clientInfo.getName()
                );
            }
            case TVBOX_K -> ToastHelper.showInfoI18n(
                    I18nKeys.MESSAGE_CLIENT_UNREGISTERED,
                    clientInfo.getName()
            );
            case ANDROID_BRIDGE -> {
                StorageHelper.delete(clientId, BridgeSourceProfile.class);
                ToastHelper.showInfoI18n(
                        I18nKeys.HOME_MESSAGE_REMOVE_SPIDER_CONFIG_SUCCEED,
                        clientInfo.getName()
                );
            }
        }
    }

    @FXML
    private void onSourceAuditBtnAction() {
        ClientInfo clientInfo = clientListView.getSelectionModel().getSelectedItem();
        Pair<Stage, SourceAuditController> stageAndController;
        Stage homeStage;
        Stage sourceAuditStage;

        if (clientInfo == null) {
            return;
        }
        clientManager.shutdownConnectingExecutor();
        clientManager.updateCurrentClient(clientInfo);
        stageAndController = FXMLUtil.load(Views.SOURCE_AUDIT);
        homeStage = WindowHelper.getStage(root);
        sourceAuditStage = stageAndController.getLeft();
        log.info("enter source audit for [{}]", clientInfo.getName());
        router.route(homeStage, sourceAuditStage);
    }

    @FXML
    private void onPlayerDownloadHyperlinkClick() {
        HostServiceHelper.showDocument(ConfigHelper.getPlayerType().getDownloadLink());
    }

    @FXML
    private void onImportApiBtnAction() {
        CommandLinksDialog importApiSelectTypeDialog = new CommandLinksDialog(
                ButtonTypes.CAT_VOD_COMMAND_LINKS_BUTTON_TYPE,
                ButtonTypes.SINGLE_LIVE_COMMAND_LINKS_BUTTON_TYPE,
                ButtonTypes.CANCEL_COMMAND_LINKS_BUTTON_TYPE
        );
        Consumer<ClientInfo> clientInfoConsumer = clientInfo -> {
            StorageHelper.save(clientInfo);
            if (!clientManager.isRegistered(clientInfo)) {
                clientManager.register(clientInfo);
                context.postEvent(new AppEvents.ClientRegisteredEvent(clientInfo));
            }
        };
        Consumer<BridgeSourceProfile> bridgeSourceProfileConsumer = profile -> {
            ClientInfo clientInfo = ClientInfo.of(profile);

            StorageHelper.save(profile);
            clientListView.getItems().removeIf(item -> item.getId().equals(clientInfo.getId()));
            clientListView.getItems().add(clientInfo);
            clientListView.getSelectionModel().select(clientInfo);
        };
        ButtonType result;
        ImportUrlApiDialog importDialog;

        importApiSelectTypeDialog.setTitle(I18nHelper.get(I18nKeys.HOME_IMPORT_API_SELECT_TYPE_TITLE));
        importApiSelectTypeDialog.setContentText(I18nHelper.get(I18nKeys.HOME_IMPORT_API_SELECT_TYPE_CONTENT));
        WindowHelper.setFontFamily(importApiSelectTypeDialog.getDialogPane(), ConfigHelper.getUsageFontFamily());
        importApiSelectTypeDialog.showAndWait();
        result = importApiSelectTypeDialog.getResult();
        if (result == ButtonTypes.CAT_VOD_COMMAND_LINKS_BUTTON_TYPE.getButtonType()) {
            importDialog = new ImportCatVodApiDialog(clientInfoConsumer, bridgeSourceProfileConsumer);
        } else if (result == ButtonTypes.SINGLE_LIVE_COMMAND_LINKS_BUTTON_TYPE.getButtonType()) {
            importDialog = new ImportSingleLiveApiDialog(clientInfoConsumer);
        } else {

            return;
        }
        importDialog.showAndWait();
        if (BaseValues.SUCCESS_STR.equals(importDialog.getResult())) {
            ToastHelper.showSuccessI18n(I18nKeys.HOME_IMPORT_API_MESSAGE_SAVE_CONFIG_SUCCEED);
        }
    }

    @FXML
    private void onLiveBtnAction() {
        ClientInfo clientInfo = clientListView.getSelectionModel().getSelectedItem();
        Pair<Stage, LiveController> stageAndController;
        Stage homeStage;
        Stage liveStage;

        if (clientInfo == null) {
            return;
        }
        if (!PlayerCheckHandler.select().handle()) {
            ToastHelper.showErrorAlert(
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND_TITLE,
                    I18nKeys.HOME_MESSAGE_PLAYER_NOT_FOUND,
                    evt -> {}
            );

            return;
        }
        clientManager.shutdownConnectingExecutor();
        clientManager.updateCurrentClient(clientInfo);
        stageAndController = FXMLUtil.load(Views.LIVE);
        homeStage = WindowHelper.getStage(root);
        liveStage = stageAndController.getLeft();
        liveStage.setTitle(I18nHelper.getFormatted(I18nKeys.LIVE_WINDOW_TITLE, clientInfo.getName()));
        router.route(homeStage, liveStage);
    }

    @FXML
    private void onShowAllIpHyperlinkAction(ActionEvent event) {
        Hyperlink hyperlink = (Hyperlink) event.getSource();

        hyperlink.setVisited(false);
        ipInfoPopOver.show(hyperlink);
    }
}
