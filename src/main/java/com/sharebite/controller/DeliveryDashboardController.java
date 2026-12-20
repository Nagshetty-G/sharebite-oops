package com.sharebite.controller;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sharebite.model.*;
import com.sharebite.service.DeliveryService;
import com.sharebite.service.DonationService;
import com.sharebite.service.NotificationService;
import com.sharebite.service.SpoilageRiskEngine;
import com.sharebite.ui.NotificationCellHelper;
import com.sharebite.ui.SceneNavigator;
import com.sharebite.ui.ToastHelper;
import com.sharebite.util.DistanceUtil;
import com.sharebite.util.SessionManager;
import com.sharebite.util.ValidationUtil;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

import java.awt.Desktop;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Zomato-style split-screen Delivery Partner Dashboard with embedded live Leaflet map,
 * OSRM routes, 3-stage active order stepper, GPS simulator, and Google Maps navigation.
 */
public class DeliveryDashboardController {
    @FXML private Label dashboardTitleLabel;
    @FXML private ToggleButton availableToggle;
    @FXML private Label liveLocationLabel;
    @FXML private ToggleButton liveShareCheck;
    @FXML private Button detectGpsBtn;

    @FXML private VBox leftPanel;
    @FXML private Button expandMapBtn;
    @FXML private HBox simulatorBar;
    @FXML private TextField simLatField;
    @FXML private TextField simLngField;
    @FXML private WebView liveMapWebView;

    @FXML private VBox activeOrderCard;
    @FXML private Label activeEtaLabel;
    @FXML private Label activeFoodLabel;
    @FXML private Label activeServingsLabel;
    @FXML private Label activePickupLabel;
    @FXML private Label activeDropLabel;
    @FXML private Label step1Label;
    @FXML private Label step2Label;
    @FXML private Label step3Label;
    @FXML private Label gpsSyncStatusLabel;
    @FXML private Button activeStageActionBtn;

    @FXML private VBox openTasksContainer;
    @FXML private ListView<Notification> notificationsList;

    private final DeliveryService deliveryService = new DeliveryService();
    private final DonationService donationService = new DonationService();
    private final SpoilageRiskEngine spoilageEngine = new SpoilageRiskEngine();
    private final NotificationService notificationService = new NotificationService();
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private final Gson gson = new Gson();
    private javafx.animation.Timeline activeSafetyTicker;

    private GeoLocation riderLocation = new GeoLocation();
    private DeliveryTask activeTask;
    private int activeUiStage = 1; // 1 = Heading to Pickup, 2 = Picked Up Order, 3 = Out for Delivery
    private WebEngine mapEngine;
    private boolean mapReady = false;
    private boolean mapExpanded = false;
    private ScheduledExecutorService liveGpsScheduler;
    private ScheduledExecutorService simScheduler;

    @FXML
    public void initialize() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current != null) {
            dashboardTitleLabel.setText(current.getDashboardTitle());
            if (current instanceof DeliveryPerson dp) {
                availableToggle.setSelected(dp.isAvailable());
                riderLocation = dp.getCurrentLocation();
            }
        }
        updateLocationLabel();
        NotificationCellHelper.applyFloatingCards(notificationsList);
        initLiveMap();
        loadTasks();
        startActiveSafetyTicker();
    }

    private void startActiveSafetyTicker() {
        if (activeSafetyTicker != null) activeSafetyTicker.stop();
        activeSafetyTicker = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(1), e -> refreshActiveSafetyStatus()));
        activeSafetyTicker.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        activeSafetyTicker.play();
        if (activeOrderCard != null) {
            activeOrderCard.sceneProperty().addListener((obs, o, n) -> {
                if (n == null && activeSafetyTicker != null) activeSafetyTicker.stop();
            });
        }
    }

    private void refreshActiveSafetyStatus() {
        if (activeTask == null) return;
        FoodDonation don = com.sharebite.util.DemoDataStore.getDonations().stream()
                .filter(d -> d.getId() == activeTask.getDonationId()).findFirst().orElse(null);
        if (don == null) return;
        SpoilageRiskEngine.SpoilageAssessment sp = spoilageEngine.assess(don, activeTask.getDropLocation());
        long minsLeft = sp.safeRemainingMinutes();
        GeoLocation target = (activeUiStage == 3 && activeTask.getDropLocation() != null)
                ? activeTask.getDropLocation() : activeTask.getPickupLocation();
        double distKm = DistanceUtil.calculateKm(riderLocation, target);
        int etaMins = Math.max(2, (int) Math.round(distKm * 4.2));

        if (spoilageEngine.isCriticalInTransit(sp)) {
            activeEtaLabel.setText(String.format("AUTO-CANCELLED (Only %dm safe left!) • %.1f°C", minsLeft, sp.ambientTempC()));
            activeEtaLabel.setStyle("-fx-text-fill: #DC2626; -fx-font-weight: 900;");
            activeStageActionBtn.setDisable(true);
            donationService.cancelForInTransitSpoilage(don, minsLeft);
            ToastHelper.showError(SceneNavigator.getPrimaryStage(),
                    "Delivery auto-cancelled: <= 25 min safe shelf-life left. Receiver notified!");
            loadTasks();
        } else if (spoilageEngine.isDelayWarning(sp)) {
            activeEtaLabel.setText(String.format("%.2f km • ~%d min • DELAY WARNING: %dm safe left!", distKm, etaMins, minsLeft));
            activeEtaLabel.setStyle("-fx-text-fill: #D97706; -fx-font-weight: 900;");
            activeStageActionBtn.setDisable(false);
        } else {
            activeEtaLabel.setText(String.format("%.2f km • ~%d min • Safe: %dh %02dm left @ %.1f°C",
                    distKm, etaMins, minsLeft / 60, minsLeft % 60, sp.ambientTempC()));
            activeEtaLabel.setStyle("");
            activeStageActionBtn.setDisable(false);
        }
    }

    private void initLiveMap() {
        mapEngine = liveMapWebView.getEngine();
        mapEngine.setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) ShareBite-Desktop/1.0");
        URL mapUrl = getClass().getResource("/map/map.html");
        if (mapUrl != null) {
            mapEngine.load(mapUrl.toExternalForm());
        }
        mapEngine.getLoadWorker().stateProperty().addListener((obs, o, n) -> {
            if (n == Worker.State.SUCCEEDED) {
                mapReady = true;
                mapEngine.executeScript("window.setDarkMode(" + SessionManager.getInstance().isDarkMode() + ");");
                mapEngine.executeScript(String.format("window.updateRiderPin(%f, %f); window.recenterRider();",
                        riderLocation.getLatitude(), riderLocation.getLongitude()));
                if (activeTask != null) {
                    renderTaskOnMap(activeTask, activeUiStage == 3 ? "OUT_FOR_DELIVERY" : "HEADING_TO_PICKUP");
                }
            }
        });
        liveMapWebView.widthProperty().addListener((obs, o, n) -> {
            if (mapReady) mapEngine.executeScript("window.refreshMapSize();");
        });
        liveMapWebView.heightProperty().addListener((obs, o, n) -> {
            if (mapReady) mapEngine.executeScript("window.refreshMapSize();");
        });
    }

    private void updateLocationLabel() {
        String coords = String.format("(%.6f, %.6f)", riderLocation.getLatitude(), riderLocation.getLongitude());
        if (liveLocationLabel != null) liveLocationLabel.setText("Live GPS Active • " + coords);
        if (simLatField != null) simLatField.setText(String.format("%.6f", riderLocation.getLatitude()));
        if (simLngField != null) simLngField.setText(String.format("%.6f", riderLocation.getLongitude()));
    }

    @FXML
    public void loadTasks() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;

        List<DeliveryTask> myTasks = deliveryService.getMyTasks(current.getId());
        activeTask = myTasks.stream()
                .filter(t -> "ASSIGNED".equals(t.getStatus()) || "PICKED_UP".equals(t.getStatus()))
                .findFirst().orElse(null);

        if (activeTask != null) {
            activeUiStage = "PICKED_UP".equals(activeTask.getStatus()) ? 3 : Math.min(activeUiStage, 2);
            renderActiveOrderCard();
        } else {
            activeOrderCard.setVisible(false);
            activeOrderCard.setManaged(false);
        }

        List<DeliveryTask> openTasks = deliveryService.getOpenTasksSortedByDistance(riderLocation);
        renderOpenTaskCards(openTasks);
        notificationsList.setItems(FXCollections.observableArrayList(
                notificationService.getUserNotifications(current.getId())));
    }

    private void renderActiveOrderCard() {
        activeOrderCard.setVisible(true);
        activeOrderCard.setManaged(true);
        activeFoodLabel.setText(activeTask.getFoodName());
        activeServingsLabel.setText(activeTask.getQuantityServings() + " meals");
        activePickupLabel.setText("Pickup: " + activeTask.getPickupAddress());
        activeDropLabel.setText("Drop: " + activeTask.getDropAddress());

        GeoLocation target = (activeUiStage == 3 && activeTask.getDropLocation() != null)
                ? activeTask.getDropLocation()
                : activeTask.getPickupLocation();
        double distKm = DistanceUtil.calculateKm(riderLocation, target);
        int etaMins = Math.max(2, (int) Math.round(distKm * 4.2));
        activeEtaLabel.setText(String.format("%.2f km • ~%d mins", distKm, etaMins));

        String activePill = "-fx-background-color: #10B981; -fx-text-fill: white; -fx-padding: 6 8; -fx-background-radius: 999; -fx-font-size: 11px; -fx-font-weight: 800;";
        String idlePill = "-fx-background-color: rgba(148,163,184,0.18); -fx-padding: 6 8; -fx-background-radius: 999; -fx-font-size: 11px; -fx-font-weight: 700;";

        step1Label.setStyle(activeUiStage == 1 ? activePill : idlePill);
        step2Label.setStyle(activeUiStage == 2 ? activePill : idlePill);
        step3Label.setStyle(activeUiStage == 3 ? activePill : idlePill);

        switch (activeUiStage) {
            case 1 -> activeStageActionBtn.setText("Arrived at Pickup");
            case 2 -> activeStageActionBtn.setText("Start Delivery to Drop");
            default -> activeStageActionBtn.setText("Mark Delivered");
        }

        renderTaskOnMap(activeTask, activeUiStage == 3 ? "OUT_FOR_DELIVERY" : "HEADING_TO_PICKUP");
    }

    private void renderOpenTaskCards(List<DeliveryTask> tasks) {
        openTasksContainer.getChildren().clear();
        if (tasks.isEmpty()) {
            Label empty = new Label("No open pickup tasks right now. Stay online!");
            empty.getStyleClass().add("subtitle");
            empty.setPadding(new Insets(18));
            openTasksContainer.getChildren().add(empty);
            return;
        }

        for (DeliveryTask task : tasks) {
            VBox card = new VBox(10);
            card.getStyleClass().add("bento-card");
            card.setPadding(new Insets(14));

            HBox top = new HBox(8);
            top.setAlignment(Pos.CENTER_LEFT);
            Label food = new Label(task.getFoodName());
            food.getStyleClass().add("title-md");
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            Label servings = new Label(task.getQuantityServings() + " meals");
            servings.setStyle("-fx-background-color: rgba(16,185,129,0.14); -fx-text-fill: #059669; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 3 10; -fx-background-radius: 999;");
            top.getChildren().addAll(food, sp, servings);

            int eta = Math.max(2, (int) Math.round(task.getDistanceKm() * 4.2));
            Label meta = new Label(String.format("%.2f km away • ~%d mins", task.getDistanceKm(), eta));
            meta.setStyle("-fx-text-fill: #EA580C; -fx-font-weight: 700; -fx-font-size: 12px;");

            VBox timeline = new VBox(3);
            timeline.getStyleClass().add("location-subcard");
            Label pLbl = new Label("● Pickup: " + task.getPickupAddress());
            pLbl.setStyle("-fx-font-weight: 700; -fx-font-size: 12px;");
            Label dLbl = new Label("▼ Drop: " + task.getDropAddress());
            dLbl.setStyle("-fx-font-weight: 700; -fx-font-size: 12px;");
            timeline.getChildren().addAll(pLbl, dLbl);

            Button acceptBtn = new Button("Accept Delivery");
            acceptBtn.getStyleClass().add("btn-primary");
            acceptBtn.setMaxWidth(Double.MAX_VALUE);
            acceptBtn.setOnAction(e -> acceptTask(task));

            card.getChildren().addAll(top, meta, timeline, acceptBtn);
            openTasksContainer.getChildren().add(card);
        }
    }

    private void renderTaskOnMap(DeliveryTask task, String stage) {
        if (!mapReady || task == null || task.getPickupLocation() == null) return;
        GeoLocation drop = task.getDropLocation() != null ? task.getDropLocation() : new GeoLocation(12.9784, 77.6408);
        String pAddr = safeJs(task.getPickupAddress());
        String dAddr = safeJs(task.getDropAddress());
        String food = safeJs(task.getFoodName() + " • " + task.getQuantityServings() + " meals");
        mapEngine.executeScript(String.format(
                "window.showDeliveryRoute(%f, %f, %f, %f, '%s', '%s', %f, %f, '%s', '%s');",
                riderLocation.getLatitude(), riderLocation.getLongitude(),
                task.getPickupLocation().getLatitude(), task.getPickupLocation().getLongitude(), pAddr, food,
                drop.getLatitude(), drop.getLongitude(), dAddr, stage));
    }

    private String safeJs(String val) {
        return val == null ? "" : val.replace("'", "").replace("\n", " ");
    }

    private void acceptTask(DeliveryTask task) {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        if (deliveryService.acceptTask(task.getId(), current.getId())) {
            activeUiStage = 1;
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Accepted '" + task.getFoodName() + "'!");
            loadTasks();
        }
    }

    @FXML
    public void handleAdvanceActiveStage() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (activeTask == null || current == null) return;
        if (activeUiStage == 1) {
            activeUiStage = 2;
            renderActiveOrderCard();
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Arrived at Pickup! Collect food & tap 'Start Delivery to Drop'.");
        } else if (activeUiStage == 2) {
            deliveryService.markPickedUp(activeTask.getId(), current.getId());
            activeUiStage = 3;
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Picked Up! Head to Drop location.");
            loadTasks();
        } else {
            boolean delivered = deliveryService.markDelivered(activeTask.getId(), current.getId());
            if (!delivered) {
                ToastHelper.showError(SceneNavigator.getPrimaryStage(),
                        "Blocked & Auto-Cancelled: <= 25 min safe shelf-life left. Receiver notified!");
                loadTasks();
                return;
            }
            activeUiStage = 1;
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Food DELIVERED! Great job.");
            loadTasks();
        }
    }

    @FXML
    public void handleNavigateActive() {
        if (activeTask == null) return;
        GeoLocation dest = (activeUiStage == 3 && activeTask.getDropLocation() != null)
                ? activeTask.getDropLocation()
                : activeTask.getPickupLocation();
        String url = String.format("https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f&travelmode=driving",
                riderLocation.getLatitude(), riderLocation.getLongitude(), dest.getLatitude(), dest.getLongitude());
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Could not open Google Maps: " + e.getMessage());
        }
    }

    @FXML
    public void handleRecenterMap() {
        if (mapReady) mapEngine.executeScript("window.recenterRider();");
    }

    @FXML
    public void handleToggleExpandMap() {
        mapExpanded = !mapExpanded;
        leftPanel.setVisible(!mapExpanded);
        leftPanel.setManaged(!mapExpanded);
        expandMapBtn.setText(mapExpanded ? "Show Panel" : "Expand Map");
        if (mapReady) mapEngine.executeScript("window.refreshMapSize();");
    }

    @FXML
    public void handleToggleSimulator() {
        boolean show = !simulatorBar.isVisible();
        simulatorBar.setVisible(show);
        simulatorBar.setManaged(show);
        if (mapReady) mapEngine.executeScript("window.refreshMapSize();");
    }

    @FXML
    public void handleApplySimulatedGps() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        try {
            double lat = ValidationUtil.parseCoordinate(simLatField.getText(), "Latitude", -90, 90);
            double lng = ValidationUtil.parseCoordinate(simLngField.getText(), "Longitude", -180, 180);
            applyNewRiderLocation(new GeoLocation(lat, lng), current);
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Simulated GPS applied.");
        } catch (Exception e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), e.getMessage());
        }
    }

    @FXML
    public void handleSimulateMovement() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        if (simScheduler != null && !simScheduler.isShutdown()) {
            simScheduler.shutdownNow();
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Simulation stopped.");
            return;
        }
        GeoLocation target = (activeTask != null)
                ? (activeUiStage == 3 && activeTask.getDropLocation() != null ? activeTask.getDropLocation() : activeTask.getPickupLocation())
                : new GeoLocation(12.9756, 77.6066);

        ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Fetching road route & simulating rider...");

        Task<List<GeoLocation>> routeTask = new Task<>() {
            @Override
            protected List<GeoLocation> call() {
                return fetchRoadWaypoints(riderLocation, target);
            }
        };

        routeTask.setOnSucceeded(e -> startWaypointSimulation(routeTask.getValue(), target, current));
        routeTask.setOnFailed(e -> startWaypointSimulation(interpolateFallback(riderLocation, target, 15), target, current));
        new Thread(routeTask, "osrm-sim-fetcher").start();
    }

    private List<GeoLocation> fetchRoadWaypoints(GeoLocation from, GeoLocation to) {
        try {
            String url = String.format(
                    "https://router.project-osrm.org/route/v1/driving/%f,%f;%f,%f?overview=full&geometries=geojson",
                    from.getLongitude(), from.getLatitude(), to.getLongitude(), to.getLatitude());
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(6)).GET().build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                JsonObject json = gson.fromJson(resp.body(), JsonObject.class);
                JsonArray routes = json.getAsJsonArray("routes");
                if (routes != null && !routes.isEmpty()) {
                    JsonArray coords = routes.get(0).getAsJsonObject()
                            .getAsJsonObject("geometry").getAsJsonArray("coordinates");
                    List<GeoLocation> pts = new ArrayList<>();
                    int step = Math.max(1, coords.size() / 35); // smooth ~35-step animation along the road
                    for (int i = 0; i < coords.size(); i += step) {
                        JsonArray c = coords.get(i).getAsJsonArray();
                        pts.add(new GeoLocation(c.get(1).getAsDouble(), c.get(0).getAsDouble()));
                    }
                    JsonArray last = coords.get(coords.size() - 1).getAsJsonArray();
                    pts.add(new GeoLocation(last.get(1).getAsDouble(), last.get(0).getAsDouble()));
                    return pts;
                }
            }
        } catch (Exception ignored) {}
        return interpolateFallback(from, to, 15);
    }

    private List<GeoLocation> interpolateFallback(GeoLocation from, GeoLocation to, int steps) {
        List<GeoLocation> pts = new ArrayList<>();
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            pts.add(new GeoLocation(
                    from.getLatitude() + (to.getLatitude() - from.getLatitude()) * t,
                    from.getLongitude() + (to.getLongitude() - from.getLongitude()) * t));
        }
        return pts;
    }

    private void startWaypointSimulation(List<GeoLocation> waypoints, GeoLocation target, User current) {
        if (waypoints == null || waypoints.isEmpty()) return;
        final int[] idx = {0};
        simScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "rider-sim");
            t.setDaemon(true);
            return t;
        });
        simScheduler.scheduleAtFixedRate(() -> {
            if (idx[0] >= waypoints.size()) {
                simScheduler.shutdownNow();
                Platform.runLater(() -> ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Rider arrived at destination!"));
                return;
            }
            GeoLocation next = waypoints.get(idx[0]++);
            Platform.runLater(() -> {
                this.riderLocation = next;
                if (current instanceof DeliveryPerson dp) dp.setCurrentLocation(next);
                deliveryService.updateLiveLocation(current.getId(), next.getLatitude(), next.getLongitude());
                updateLocationLabel();
                if (mapReady) {
                    mapEngine.executeScript(String.format("window.updateRiderPin(%f, %f);", next.getLatitude(), next.getLongitude()));
                }
                if (activeTask != null) {
                    double distKm = DistanceUtil.calculateKm(next, target);
                    int etaMins = Math.max(1, (int) Math.round(distKm * 4.2));
                    activeEtaLabel.setText(String.format("%.2f km • ~%d mins", distKm, etaMins));
                }
            });
        }, 0, 500, TimeUnit.MILLISECONDS);
    }

    @FXML
    public void handleDetectLiveGps() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        detectGpsBtn.setDisable(true);
        Task<GeoLocation> gpsTask = new Task<>() {
            @Override
            protected GeoLocation call() throws Exception {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://ipapi.co/json/"))
                        .timeout(Duration.ofSeconds(6))
                        .header("User-Agent", "ShareBite-JavaFX/1.0")
                        .GET().build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    JsonObject json = gson.fromJson(resp.body(), JsonObject.class);
                    if (json.has("latitude") && json.has("longitude")) {
                        return new GeoLocation(json.get("latitude").getAsDouble(), json.get("longitude").getAsDouble());
                    }
                }
                throw new IllegalStateException("GPS unavailable");
            }
        };
        gpsTask.setOnSucceeded(e -> Platform.runLater(() -> {
            detectGpsBtn.setDisable(false);
            applyNewRiderLocation(gpsTask.getValue(), current);
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Live GPS detected!");
        }));
        gpsTask.setOnFailed(e -> Platform.runLater(() -> {
            detectGpsBtn.setDisable(false);
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "GPS offline — open GPS Simulator to test.");
        }));
        new Thread(gpsTask, "delivery-gps-worker").start();
    }

    @FXML
    public void handleToggleLiveShare() {
        if (liveShareCheck.isSelected()) {
            liveGpsScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "rider-live-share");
                t.setDaemon(true);
                return t;
            });
            liveGpsScheduler.scheduleAtFixedRate(() -> {
                User current = SessionManager.getInstance().getCurrentUser();
                if (current != null && liveShareCheck.isSelected()) {
                    deliveryService.updateLiveLocation(current.getId(),
                            riderLocation.getLatitude(), riderLocation.getLongitude());
                } else if (liveGpsScheduler != null) {
                    liveGpsScheduler.shutdownNow();
                }
            }, 0, 10, TimeUnit.SECONDS);
            gpsSyncStatusLabel.setText("Live GPS Active • Updating every 10s");
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Live location sharing ON (every 10s)");
        } else {
            if (liveGpsScheduler != null) { liveGpsScheduler.shutdownNow(); liveGpsScheduler = null; }
            gpsSyncStatusLabel.setText("Live GPS Paused");
        }
    }

    private void applyNewRiderLocation(GeoLocation loc, User current) {
        this.riderLocation = loc;
        if (current instanceof DeliveryPerson dp) dp.setCurrentLocation(loc);
        deliveryService.updateLiveLocation(current.getId(), loc.getLatitude(), loc.getLongitude());
        updateLocationLabel();
        if (mapReady) {
            mapEngine.executeScript(String.format("window.updateRiderPin(%f, %f);", loc.getLatitude(), loc.getLongitude()));
        }
        loadTasks();
    }

    @FXML
    public void handleToggleAvailability() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        boolean avail = availableToggle.isSelected();
        deliveryService.toggleAvailability(current.getId(), avail);
        ToastHelper.showInfo(SceneNavigator.getPrimaryStage(),
                avail ? "You are now AVAILABLE for pickups." : "You are now OFFLINE.");
    }
}
