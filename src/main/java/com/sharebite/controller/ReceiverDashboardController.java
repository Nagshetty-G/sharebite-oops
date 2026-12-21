package com.sharebite.controller;

import com.sharebite.exception.DonationAlreadyClaimedException;
import com.sharebite.exception.DonationExpiredException;
import com.sharebite.exception.InvalidInputException;
import com.sharebite.i18n.I18nManager;
import com.sharebite.model.*;
import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;
import com.sharebite.service.DonationService;
import com.sharebite.service.FairnessMatchingService;
import com.sharebite.service.FeedbackService;
import com.sharebite.service.NotificationService;
import com.sharebite.service.SpoilageRiskEngine;
import com.sharebite.ui.NotificationCellHelper;
import com.sharebite.ui.SceneNavigator;
import com.sharebite.ui.ToastHelper;
import com.sharebite.ui.animation.AnimationHelper;
import com.sharebite.util.DistanceUtil;
import com.sharebite.util.GeocodingUtil;
import com.sharebite.util.SessionManager;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

import java.net.URL;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Receiver Dashboard with modern Food Drop cards, live Best-Before countdown pills,
 * instant Claim CTA, and Zomato-style Live Order Tracker + mini map preview.
 */
public class ReceiverDashboardController {
    @FXML private Label dashboardTitleLabel;
    @FXML private TextField searchField;
    @FXML private ComboBox<String> foodTypeFilter;
    @FXML private TextField maxDistanceField;
    @FXML private TextField minServingsField;
    @FXML private ComboBox<String> lastMealHoursCombo;
    @FXML private TextField capacityField;
    @FXML private TextField recAddrField;
    @FXML private TextField recLatField;
    @FXML private TextField recLngField;
    @FXML private FlowPane availableCardsContainer;

    @FXML private HBox receiverTrackerCard;
    @FXML private Label trackerFoodLabel;
    @FXML private Label trackerDetailLabel;
    @FXML private Label recStep1;
    @FXML private Label recStep2;
    @FXML private Label recStep3;
    @FXML private Label recStep4;
    @FXML private WebView receiverMapWebView;

    @FXML private TableView<FoodDonation> claimedTable;
    @FXML private TableColumn<FoodDonation, Number> colClaimId;
    @FXML private TableColumn<FoodDonation, String> colClaimFood;
    @FXML private TableColumn<FoodDonation, Number> colClaimServings;
    @FXML private TableColumn<FoodDonation, String> colClaimDonor;
    @FXML private TableColumn<FoodDonation, String> colClaimStatus;

    @FXML private ComboBox<Integer> ratingCombo;
    @FXML private TextField feedbackField;
    @FXML private ListView<Notification> notificationsList;

    private final DonationService donationService = new DonationService();
    private final FeedbackService feedbackService = new FeedbackService();
    private final NotificationService notificationService = new NotificationService();
    private GeoLocation receiverOrigin = new GeoLocation();
    private WebEngine miniMapEngine;
    private boolean miniMapReady = false;
    private Timeline liveTicker;
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("hh:mm a");

    @FXML
    public void initialize() {
        User user = SessionManager.getInstance().getCurrentUser();
        if (user != null) {
            dashboardTitleLabel.setText(user.getDashboardTitle());
            if (user instanceof Receiver r) {
                receiverOrigin = r.getLocation();
            }
        }
        if (recLatField != null && receiverOrigin != null) {
            recLatField.setText(String.format("%.4f", receiverOrigin.getLatitude()));
            recLatField.setOnAction(e -> handleFilter());
        }
        if (recLngField != null && receiverOrigin != null) {
            recLngField.setText(String.format("%.4f", receiverOrigin.getLongitude()));
            recLngField.setOnAction(e -> handleFilter());
        }
        if (recAddrField != null) {
            recAddrField.setOnAction(e -> resolveReceiverAddress(recAddrField.getText()));
            recAddrField.focusedProperty().addListener((obs, oldF, newF) -> {
                if (!newF) resolveReceiverAddress(recAddrField.getText());
            });
        }
        foodTypeFilter.getItems().setAll("ALL", "VEG", "NON_VEG", "VEGAN");
        foodTypeFilter.setValue("ALL");
        if (lastMealHoursCombo != null) {
            lastMealHoursCombo.getItems().setAll("48h+ since last meal", "24h since last meal", "12h since last meal", "6h since last meal", "Just ate (0h)");
            if (user instanceof Receiver r && r.getLastMealReceivedAt() != null) {
                long h = Math.max(0, Duration.between(r.getLastMealReceivedAt(), LocalDateTime.now()).toHours());
                lastMealHoursCombo.setValue(h >= 36 ? "48h+ since last meal" : h >= 18 ? "24h since last meal" : h >= 9 ? "12h since last meal" : h >= 3 ? "6h since last meal" : "Just ate (0h)");
            } else {
                lastMealHoursCombo.setValue("24h since last meal");
            }
            lastMealHoursCombo.setOnAction(e -> applyShelterHungerProfile());
        }
        if (capacityField != null) {
            int cap = (user instanceof Receiver r && r.getCapacityServings() > 0) ? r.getCapacityServings() : 80;
            capacityField.setText(String.valueOf(cap));
            capacityField.setOnAction(e -> applyShelterHungerProfile());
        }
        ratingCombo.getItems().setAll(5, 4, 3, 2, 1);
        ratingCombo.setValue(5);

        colClaimId.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getId()));
        colClaimFood.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFoodName()));
        colClaimServings.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getQuantityServings()));
        colClaimDonor.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDonorName()));
        colClaimStatus.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));

        claimedTable.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> {
            if (sel != null) updateLiveTracker(sel);
        });

        initMiniMap();
        NotificationCellHelper.applyFloatingCards(notificationsList);
        handleFilter();
        loadClaimedDonations();
        startLiveTicker();
    }

    private void startLiveTicker() {
        if (liveTicker != null) liveTicker.stop();
        liveTicker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> refreshCardLiveLabels()));
        liveTicker.setCycleCount(Timeline.INDEFINITE);
        liveTicker.play();
        if (availableCardsContainer != null) {
            availableCardsContainer.sceneProperty().addListener((obs, oldScene, newScene) -> {
                if (newScene == null && liveTicker != null) liveTicker.stop();
            });
        }
    }

    private void refreshCardLiveLabels() {
        if (availableCardsContainer == null) return;
        for (javafx.scene.Node n : availableCardsContainer.getChildren()) {
            if (!(n instanceof VBox card)) continue;
            Object ud = card.getUserData();
            if (!(ud instanceof FoodDonation d)) continue;
            Label spoilagePill = (Label) card.lookup("#spoilagePill");
            Label agePill = (Label) card.lookup("#agePill");
            Label expiryPill = (Label) card.lookup("#expiryPill");
            if (spoilagePill != null) {
                SpoilageRiskEngine.SpoilageAssessment sp = donationService.assessSpoilage(d, receiverOrigin);
                spoilagePill.setText(formatSpoilageText(sp));
            }
            if (agePill != null) {
                agePill.setText("Donated " + formatElapsedAge(d.getPreparedTime() != null ? d.getPreparedTime() : d.getCreatedAt()));
            }
            if (expiryPill != null) {
                expiryPill.setText(formatCountdownText(d.getBestBeforeTime()));
            }
        }
    }

    private void initMiniMap() {
        miniMapEngine = receiverMapWebView.getEngine();
        miniMapEngine.setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) ShareBite-Desktop/1.0");
        URL url = getClass().getResource("/map/map.html");
        if (url != null) miniMapEngine.load(url.toExternalForm());
        miniMapEngine.getLoadWorker().stateProperty().addListener((obs, o, n) -> {
            if (n == Worker.State.SUCCEEDED) {
                miniMapReady = true;
                miniMapEngine.executeScript("window.setDarkMode(" + SessionManager.getInstance().isDarkMode() + ");");
                if (!claimedTable.getItems().isEmpty()) {
                    updateLiveTracker(claimedTable.getItems().get(0));
                }
            }
        });
    }

    private void resolveReceiverAddress(String addr) {
        if (addr == null || addr.trim().length() < 3) return;
        GeocodingUtil.geocodeAsync(addr).thenAccept(opt -> opt.ifPresent(loc ->
                javafx.application.Platform.runLater(() -> {
                    receiverOrigin = loc;
                    if (recLatField != null) recLatField.setText(String.format("%.4f", loc.getLatitude()));
                    if (recLngField != null) recLngField.setText(String.format("%.4f", loc.getLongitude()));
                    handleFilter();
                })));
    }

    private void applyShelterHungerProfile() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current instanceof Receiver rec) {
            String sel = lastMealHoursCombo != null ? lastMealHoursCombo.getValue() : "24h since last meal";
            int hrs = sel != null && sel.startsWith("48") ? 48 : sel != null && sel.startsWith("24") ? 24 : sel != null && sel.startsWith("12") ? 12 : sel != null && sel.startsWith("6") ? 6 : 0;
            rec.setLastMealReceivedAt(LocalDateTime.now().minusHours(hrs));
            if (capacityField != null) {
                int cap = (int) parseDoubleOr(capacityField.getText(), rec.getCapacityServings());
                if (cap > 0) rec.setCapacityServings(cap);
            }
        }
        handleFilter();
    }

    @FXML
    public void handleFilter() {
        if (recLatField != null && recLngField != null) {
            double lat = parseDoubleOr(recLatField.getText(), receiverOrigin.getLatitude());
            double lng = parseDoubleOr(recLngField.getText(), receiverOrigin.getLongitude());
            if (lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
                receiverOrigin = new GeoLocation(lat, lng);
            }
        }
        User current = SessionManager.getInstance().getCurrentUser();
        Receiver rec = (current instanceof Receiver r) ? r : null;
        List<FoodDonation> base = (rec != null)
                ? donationService.getAvailableDonationsFairnessRanked(rec)
                : donationService.getAvailableDonationsSorted(receiverOrigin);
        String kw = searchField.getText() != null ? searchField.getText().trim().toLowerCase() : "";
        String typeStr = foodTypeFilter.getValue();
        double maxKm = parseDoubleOr(maxDistanceField.getText(), Double.MAX_VALUE);
        int minServ = (int) parseDoubleOr(minServingsField.getText(), 0);

        List<FoodDonation> filtered = base.stream()
                .filter(d -> kw.isEmpty() || d.getFoodName().toLowerCase().contains(kw))
                .filter(d -> "ALL".equals(typeStr) || d.getFoodType() == FoodType.valueOf(typeStr))
                .filter(d -> DistanceUtil.calculateKm(receiverOrigin, d.getLocation()) <= maxKm)
                .filter(d -> d.getRemainingServings() >= minServ)
                .filter(d -> donationService.assessSpoilage(d, receiverOrigin).safeRemainingMinutes() > 0)
                .toList();

        renderFoodDropCards(filtered, rec);
    }

    private void renderFoodDropCards(List<FoodDonation> items, Receiver rec) {
        availableCardsContainer.getChildren().clear();
        if (items.isEmpty()) {
            Label empty = new Label("No surplus food drops match your filters right now.");
            empty.getStyleClass().add("subtitle");
            empty.setPadding(new Insets(24));
            availableCardsContainer.getChildren().add(empty);
            return;
        }

        for (FoodDonation d : items) {
            VBox card = new VBox(10);
            card.getStyleClass().add("bento-card");
            card.setPrefWidth(340);
            AnimationHelper.attachHoverScale(card);

            // Top Row: Dietary Badge + Distance Pill + Fairness Tier
            HBox top = new HBox(8);
            top.setAlignment(Pos.CENTER_LEFT);
            Label diet = new Label(d.getFoodType().toString());
            String dietStyle = d.getFoodType() == FoodType.NON_VEG
                    ? "-fx-background-color: rgba(239,68,68,0.14); -fx-text-fill: #DC2626;"
                    : "-fx-background-color: rgba(16,185,129,0.14); -fx-text-fill: #059669;";
            diet.setStyle(dietStyle + " -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 10; -fx-background-radius: 999;");

            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);

            double km = DistanceUtil.calculateKm(receiverOrigin, d.getLocation());
            Label dist = new Label(String.format("%.2f km", km));
            dist.setStyle("-fx-background-color: rgba(249,115,22,0.14); -fx-text-fill: #EA580C; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
            top.getChildren().addAll(diet, sp, dist);

            // Dish Title + Remaining / Total Servings Pill + Fairness Pill
            Label title = new Label(d.getFoodName());
            title.getStyleClass().add("title-md");
            title.setWrapText(true);

            int total = d.getQuantityServings();
            int rem = d.getRemainingServings();
            int claimed = Math.max(0, total - rem);
            int fairCap = donationService.getFairShareCap(d, rec);
            long lockSec = donationService.getPriorityWindowRemainingSeconds(d, rec);

            HBox pills = new HBox(6);
            Label serv = new Label(I18nManager.get("split.remaining") + ": " + rem + "/" + total);
            serv.setStyle("-fx-background-color: #10B981; -fx-text-fill: white; -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 9; -fx-background-radius: 999;");

            FairnessMatchingService.FairnessScore fs = donationService.assessFairness(d, rec);
            String tierText = "HIGH_PRIORITY".equals(fs.tier())
                    ? "HIGH PRIORITY"
                    : "BALANCED".equals(fs.tier()) ? "BALANCED PRIORITY" : "STANDARD PRIORITY";
            Label fairPill = new Label(String.format("%s • %d/100 (%dh wait • %d%% fit)",
                    tierText, fs.normalizedScore100(), fs.hoursSinceLastMeal(), fs.capacityFitPct()));
            String fairBg = "HIGH_PRIORITY".equals(fs.tier())
                    ? "-fx-background-color: rgba(79,70,229,0.18); -fx-text-fill: #4338CA;"
                    : "-fx-background-color: rgba(99,102,241,0.12); -fx-text-fill: #4F46E5;";
            fairPill.setStyle(fairBg + " -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 9; -fx-background-radius: 999;");
            fairPill.setWrapText(true);
            pills.getChildren().addAll(serv, fairPill);

            // Live Split-Progress Bar + Multi-Shelter Claim Ledger + Fair-Share Cap
            double progress = total > 0 ? (double) claimed / total : 0.0;
            ProgressBar splitBar = new ProgressBar(progress);
            splitBar.setMaxWidth(Double.MAX_VALUE);
            splitBar.setPrefHeight(8);
            List<String> ledger = donationService.getClaimsLedger(d.getId());
            String ledgerTxt = ledger.isEmpty()
                    ? String.format("Fair-Share Cap: max %d servings per shelter", fairCap)
                    : "Split across: " + String.join(" • ", ledger) + " | Cap: " + fairCap;
            Label ledgerLbl = new Label(ledgerTxt);
            ledgerLbl.setWrapText(true);
            ledgerLbl.setStyle("-fx-font-size: 11px; -fx-opacity: 0.85;");

            // Dynamic Spoilage & Safe-Transit Risk Pill
            SpoilageRiskEngine.SpoilageAssessment spoilage = donationService.assessSpoilage(d, receiverOrigin);
            String riskStyle = switch (spoilage.riskLevel()) {
                case SAFE -> "-fx-background-color: rgba(16,185,129,0.14); -fx-text-fill: #059669;";
                case CAUTION -> "-fx-background-color: rgba(245,158,11,0.18); -fx-text-fill: #D97706;";
                case UNSAFE -> "-fx-background-color: rgba(239,68,68,0.18); -fx-text-fill: #DC2626;";
            };
            Label spoilagePill = new Label(formatSpoilageText(spoilage));
            spoilagePill.setId("spoilagePill");
            spoilagePill.setStyle(riskStyle + " -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 10; -fx-background-radius: 999;");

            Label agePill = new Label("Donated " + formatElapsedAge(d.getPreparedTime() != null ? d.getPreparedTime() : d.getCreatedAt()));
            agePill.setId("agePill");
            agePill.setStyle("-fx-background-color: rgba(148,163,184,0.16); -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 10; -fx-background-radius: 999;");

            Label expiryPill = buildCountdownPill(d.getBestBeforeTime());
            expiryPill.setId("expiryPill");

            // Donor & Pickup Address
            Label donor = new Label("From: " + (d.getDonorName() != null ? d.getDonorName() : "Verified Donor"));
            donor.setStyle("-fx-font-weight: 700; -fx-font-size: 12.5px;");
            Label addr = new Label("Pickup: " + d.getPickupAddress());
            addr.setWrapText(true);
            addr.getStyleClass().add("subtitle");

            // Split-Batch Claim Row (capped by Fair-Share Cap + Priority Window)
            int defaultBatch = Math.min(rem, fairCap);
            TextField batchField = new TextField(String.valueOf(defaultBatch));
            batchField.setPrefWidth(72);

            Button claimBtn = new Button(lockSec > 0
                    ? String.format("Priority Window (%dm %02ds)", lockSec / 60, lockSec % 60)
                    : I18nManager.get("split.claim_batch"));
            claimBtn.getStyleClass().add("btn-accent");
            claimBtn.setDisable(!spoilage.isSafeToClaim() || lockSec > 0);
            HBox.setHgrow(claimBtn, Priority.ALWAYS);
            claimBtn.setMaxWidth(Double.MAX_VALUE);
            claimBtn.setOnAction(e -> {
                try {
                    int qty = Integer.parseInt(batchField.getText().trim());
                    if (qty <= 0 || qty > rem) {
                        ToastHelper.showError(SceneNavigator.getPrimaryStage(), I18nManager.get("split.invalid_qty"));
                        return;
                    }
                    claimDonationBatch(d, qty);
                } catch (NumberFormatException ex) {
                    ToastHelper.showError(SceneNavigator.getPrimaryStage(), I18nManager.get("split.invalid_qty"));
                }
            });

            HBox claimRow = new HBox(8, batchField, claimBtn);
            claimRow.setAlignment(Pos.CENTER_LEFT);

            card.setUserData(d);
            card.getChildren().addAll(top, title, pills, splitBar, ledgerLbl, spoilagePill, agePill, expiryPill, donor, addr, claimRow);

            // If Unsafe Transit due to distance, provide inline Re-Edit Location box (place name or Lat/Lng)
            if (!spoilage.isSafeToClaim()) {
                TextField newAddr = new TextField();
                newAddr.setPromptText("Nearer area (e.g. Indiranagar)");
                HBox.setHgrow(newAddr, Priority.ALWAYS);
                Button moveLocBtn = new Button("Set Nearer Drop");
                moveLocBtn.getStyleClass().add("btn-outline");
                moveLocBtn.setOnAction(ev -> {
                    if (newAddr.getText() != null && !newAddr.getText().isBlank()) {
                        resolveReceiverAddress(newAddr.getText());
                    }
                });
                newAddr.setOnAction(ev -> moveLocBtn.fire());
                HBox relocBox = new HBox(6, newAddr, moveLocBtn);
                relocBox.setAlignment(Pos.CENTER_LEFT);
                card.getChildren().add(relocBox);
            }
            availableCardsContainer.getChildren().add(card);
        }
    }

    private String formatSpoilageText(SpoilageRiskEngine.SpoilageAssessment spoilage) {
        String riskLabel = switch (spoilage.riskLevel()) {
            case SAFE -> I18nManager.get("spoilage.safe");
            case CAUTION -> I18nManager.get("spoilage.caution");
            case UNSAFE -> I18nManager.get("spoilage.unsafe");
        };
        long safeH = spoilage.safeRemainingMinutes() / 60;
        long safeM = spoilage.safeRemainingMinutes() % 60;
        long rideMin = spoilage.estimatedTransitMinutes();
        String rideStr = rideMin >= 60 ? String.format("~%dh %dm ride", rideMin / 60, rideMin % 60) : String.format("~%d min ride", rideMin);
        return String.format("%d%% %s • Safe ~%dh %02dm @ %.1f°C • %s (%s)",
                spoilage.freshnessScore(), I18nManager.get("spoilage.fresh"),
                safeH, safeM, spoilage.ambientTempC(), riskLabel, rideStr);
    }

    private String formatElapsedAge(LocalDateTime ts) {
        if (ts == null) return "0s ago";
        long secs = Math.max(0L, Duration.between(ts, LocalDateTime.now()).getSeconds());
        long h = secs / 3600;
        long m = (secs % 3600) / 60;
        long s = secs % 60;
        if (h > 0) return String.format("%dh %dm %02ds ago", h, m, s);
        if (m > 0) return String.format("%dm %02ds ago", m, s);
        return s + "s ago";
    }

    private String formatCountdownText(LocalDateTime bestBefore) {
        if (bestBefore == null) return "Fresh";
        long secs = Duration.between(LocalDateTime.now(), bestBefore).getSeconds();
        if (secs <= 0) return "Expired";
        long h = secs / 3600;
        long m = (secs % 3600) / 60;
        long s = secs % 60;
        return String.format("Expires in %dh %02dm %02ds (%s)", h, m, s, bestBefore.format(CLOCK_FMT));
    }

    private Label buildCountdownPill(LocalDateTime bestBefore) {
        String text = formatCountdownText(bestBefore);
        long mins = bestBefore != null ? Duration.between(LocalDateTime.now(), bestBefore).toMinutes() : 999;
        String style = mins <= 0
                ? "-fx-background-color: rgba(239,68,68,0.18); -fx-text-fill: #DC2626;"
                : mins < 60
                ? "-fx-background-color: rgba(239,68,68,0.16); -fx-text-fill: #DC2626;"
                : "-fx-background-color: rgba(16,185,129,0.14); -fx-text-fill: #059669;";
        Label pill = new Label(text);
        pill.setStyle(style + " -fx-font-weight: 800; -fx-font-size: 11px; -fx-padding: 4 10; -fx-background-radius: 999;");
        return pill;
    }

    private void claimDonationBatch(FoodDonation selected, int batchServings) {
        User current = SessionManager.getInstance().getCurrentUser();
        if (selected == null || current == null) return;
        try {
            donationService.claimBatch(selected.getId(), current.getId(), batchServings, receiverOrigin);
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(),
                    "Claimed " + batchServings + " servings of '" + selected.getFoodName() + "'!");
            handleFilter();
            loadClaimedDonations();
        } catch (DonationExpiredException | DonationAlreadyClaimedException e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), e.getMessage());
            handleFilter();
        }
    }

    @FXML
    public void handleOpenMap() {
        SceneNavigator.openModal("/fxml/map_view.fxml", "Available Food Map");
    }

    @FXML
    public void loadClaimedDonations() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        List<FoodDonation> claimed = donationService.getDonationsByReceiver(current.getId());
        claimedTable.setItems(FXCollections.observableArrayList(claimed));
        claimedTable.refresh();
        if (!claimed.isEmpty()) {
            updateLiveTracker(claimed.get(0));
        } else {
            receiverTrackerCard.setVisible(false);
            receiverTrackerCard.setManaged(false);
        }
        notificationsList.setItems(FXCollections.observableArrayList(notificationService.getUserNotifications(current.getId())));
    }

    private void updateLiveTracker(FoodDonation d) {
        receiverTrackerCard.setVisible(true);
        receiverTrackerCard.setManaged(true);
        trackerFoodLabel.setText(d.getFoodName() + " (" + d.getQuantityServings() + " meals)");

        DonationStatus st = d.getStatus();
        int step = switch (st) {
            case CLAIMED -> 1;
            case ASSIGNED -> 2;
            case PICKED_UP -> 3;
            case DELIVERED -> 4;
            default -> 1;
        };

        String doneStyle = "-fx-background-color: #10B981; -fx-text-fill: white; -fx-padding: 6 10; -fx-background-radius: 999; -fx-font-size: 11.5px; -fx-font-weight: 800;";
        String idleStyle = "-fx-background-color: rgba(148,163,184,0.18); -fx-padding: 6 10; -fx-background-radius: 999; -fx-font-size: 11.5px; -fx-font-weight: 700;";
        recStep1.setStyle(step >= 1 ? doneStyle : idleStyle);
        recStep2.setStyle(step >= 2 ? doneStyle : idleStyle);
        recStep3.setStyle(step >= 3 ? doneStyle : idleStyle);
        recStep4.setStyle(step >= 4 ? doneStyle : idleStyle);

        trackerDetailLabel.setText(switch (step) {
            case 1 -> "Claimed! Waiting for a volunteer Delivery Partner to accept.";
            case 2 -> "Rider assigned and heading to " + d.getPickupAddress() + ".";
            case 3 -> "Food picked up! Rider is on the way to you.";
            default -> "Delivered! Confirm receipt and leave feedback below.";
        });

        if (miniMapReady && d.getLocation() != null) {
            miniMapEngine.executeScript(String.format(
                    "window.showDeliveryRoute(%f, %f, %f, %f, '%s', '%s', %f, %f, 'Your Location', '%s');",
                    receiverOrigin.getLatitude(), receiverOrigin.getLongitude(),
                    d.getLocation().getLatitude(), d.getLocation().getLongitude(),
                    d.getPickupAddress().replace("'", ""), d.getFoodName().replace("'", ""),
                    receiverOrigin.getLatitude(), receiverOrigin.getLongitude(),
                    step >= 3 ? "OUT_FOR_DELIVERY" : "HEADING_TO_PICKUP"));
        }
    }

    @FXML
    public void handleConfirmReceipt() {
        FoodDonation selected = claimedTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Select a claimed donation.");
            return;
        }
        try {
            donationService.confirmReceipt(selected);
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Receipt confirmed. Thank you!");
            loadClaimedDonations();
        } catch (InvalidInputException e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), e.getMessage());
        }
    }

    @FXML
    public void handleSubmitFeedback() {
        FoodDonation selected = claimedTable.getSelectionModel().getSelectedItem();
        User current = SessionManager.getInstance().getCurrentUser();
        if (selected == null || current == null) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Select a claimed donation to rate.");
            return;
        }
        int rating = ratingCombo.getValue() != null ? ratingCombo.getValue() : 5;
        feedbackService.submitFeedback(selected.getId(), current.getId(), rating, feedbackField.getText());
        feedbackField.clear();
        ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Feedback submitted!");
    }

    private double parseDoubleOr(String text, double fallback) {
        try {
            return (text == null || text.isBlank()) ? fallback : Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
