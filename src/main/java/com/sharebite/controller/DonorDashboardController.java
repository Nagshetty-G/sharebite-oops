package com.sharebite.controller;

import com.sharebite.exception.InvalidInputException;
import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.Notification;
import com.sharebite.model.User;
import com.sharebite.model.enums.FoodType;
import com.sharebite.service.DonationService;
import com.sharebite.service.NotificationService;
import com.sharebite.service.SpoilageRiskEngine;
import com.sharebite.ui.NotificationCellHelper;
import com.sharebite.ui.SceneNavigator;
import com.sharebite.ui.ToastHelper;
import com.sharebite.util.CsvUtil;
import com.sharebite.util.GeocodingUtil;
import com.sharebite.util.SessionManager;
import com.sharebite.util.ValidationUtil;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.stage.FileChooser;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Controller for the Donor Dashboard (post food, safety checklist, history TableView, CSV export). */
public class DonorDashboardController {
    @FXML private Label dashboardTitleLabel;
    @FXML private TextField foodNameField;
    @FXML private ChoiceBox<FoodType> foodTypeChoice;
    @FXML private TextField servingsField;
    @FXML private TextField pickupWindowField;
    @FXML private DatePicker bestBeforeDatePicker;
    @FXML private ComboBox<Integer> hoursValidCombo;
    @FXML private TextField pickupAddressField;
    @FXML private TextField latField;
    @FXML private TextField lngField;
    @FXML private TextArea notesField;
    @FXML private CheckBox safetyFreshCheck;
    @FXML private CheckBox safetyPackedCheck;
    @FXML private Label formErrorLabel;

    // Quick-select chips & Live Preview controls
    @FXML private ToggleButton chipVeg;
    @FXML private ToggleButton chipNonVeg;
    @FXML private ToggleButton chipVegan;
    @FXML private ToggleButton chipBakery;
    @FXML private Label previewTypeBadge;
    @FXML private Label previewFoodNameLabel;
    @FXML private Label previewServingsPill;
    @FXML private Label previewExpiryPill;
    @FXML private Label previewWindowLabel;
    @FXML private Label previewAddressLabel;
    @FXML private Label impactMealsLabel;
    @FXML private Label impactCo2Label;

    @FXML private TableView<FoodDonation> donationsTable;
    @FXML private TableColumn<FoodDonation, Number> colId;
    @FXML private TableColumn<FoodDonation, String> colFood;
    @FXML private TableColumn<FoodDonation, String> colType;
    @FXML private TableColumn<FoodDonation, Number> colServings;
    @FXML private TableColumn<FoodDonation, String> colBestBefore;
    @FXML private TableColumn<FoodDonation, String> colStatus;
    @FXML private TableColumn<FoodDonation, String> colReceiver;
    @FXML private ListView<Notification> notificationsList;

    // History KPI strip & filter chips
    @FXML private Label kpiTotalDropsLabel;
    @FXML private Label kpiServingsSharedLabel;
    @FXML private Label kpiMealsClaimedLabel;
    @FXML private TextField historySearchField;
    @FXML private ToggleButton filterAllChip;
    @FXML private ToggleButton filterPostedChip;
    @FXML private ToggleButton filterClaimedChip;
    @FXML private ToggleButton filterCancelledChip;

    private final List<FoodDonation> allDonorDonations = new ArrayList<>();
    private static final DateTimeFormatter CLEAN_TIME_FMT = DateTimeFormatter.ofPattern("dd MMM, hh:mm a");

    private final DonationService donationService = new DonationService();
    private final NotificationService notificationService = new NotificationService();
    private final SpoilageRiskEngine spoilageEngine = new SpoilageRiskEngine();

    @FXML
    public void initialize() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current != null) {
            dashboardTitleLabel.setText(current.getDashboardTitle());
        }
        foodTypeChoice.getItems().setAll(FoodType.values());
        foodTypeChoice.setValue(FoodType.VEG);
        bestBeforeDatePicker.setValue(LocalDate.now());
        hoursValidCombo.getItems().setAll(2, 4, 6, 8, 12, 24);
        hoursValidCombo.setValue(4);

        colId.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getId()));
        colFood.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFoodName()));
        colType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFoodType().getDisplayName()));
        colServings.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getQuantityServings()));
        colBestBefore.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getBestBeforeTime())));
        colStatus.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));
        colReceiver.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getReceiverName() != null ? c.getValue().getReceiverName() : "-"));

        NotificationCellHelper.applyFloatingCards(notificationsList);
        setupHistoryTableAndFilters();
        setupChipsAndLivePreview();
        loadDonorDonations();
    }

    private void setupHistoryTableAndFilters() {
        ToggleGroup filterGroup = new ToggleGroup();
        filterAllChip.setToggleGroup(filterGroup);
        filterPostedChip.setToggleGroup(filterGroup);
        filterClaimedChip.setToggleGroup(filterGroup);
        filterCancelledChip.setToggleGroup(filterGroup);
        filterAllChip.setSelected(true);
        refreshHistoryChipStyles(filterAllChip);

        historySearchField.textProperty().addListener((obs, o, n) -> applyHistoryFilters());

        Label emptyState = new Label("No drops posted yet — share your first surplus meal!");
        emptyState.setStyle("-fx-font-size: 14px; -fx-font-weight: 700; -fx-opacity: 0.65; -fx-padding: 32;");
        donationsTable.setPlaceholder(emptyState);

        colType.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setGraphic(null); setText(null); return; }
                Label pill = new Label(item);
                String style = item.contains("Non")
                        ? "-fx-background-color: rgba(249,115,22,0.16); -fx-text-fill: #EA580C;"
                        : item.contains("Vegan")
                        ? "-fx-background-color: rgba(20,184,166,0.16); -fx-text-fill: #0F766E;"
                        : "-fx-background-color: rgba(16,185,129,0.16); -fx-text-fill: #059669;";
                pill.setStyle(style + " -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
                setGraphic(pill);
                setText(null);
            }
        });

        colServings.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setGraphic(null); setText(null); return; }
                Label pill = new Label(item.intValue() + " meals");
                pill.setStyle("-fx-background-color: rgba(148,163,184,0.16); -fx-font-weight: 800; -fx-font-size: 12px; -fx-padding: 4 10; -fx-background-radius: 999;");
                setGraphic(pill);
                setText(null);
            }
        });

        colBestBefore.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                try {
                    LocalDateTime dt = LocalDateTime.parse(item);
                    setText(dt.format(CLEAN_TIME_FMT));
                } catch (Exception e) {
                    setText(item);
                }
            }
        });

        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setGraphic(null); setText(null); return; }
                Label pill = new Label(item);
                String style = switch (item) {
                    case "Claimed", "Delivered" -> "-fx-background-color: rgba(16,185,129,0.18); -fx-text-fill: #059669;";
                    case "Posted", "Assigned", "Picked Up" -> "-fx-background-color: rgba(59,130,246,0.16); -fx-text-fill: #2563EB;";
                    default -> "-fx-background-color: rgba(239,68,68,0.14); -fx-text-fill: #DC2626;";
                };
                pill.setStyle(style + " -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 11; -fx-background-radius: 999;");
                setGraphic(pill);
                setText(null);
            }
        });

        colReceiver.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setGraphic(null); setText(null); return; }
                if ("-".equals(item.trim()) || item.isBlank()) {
                    Label waiting = new Label("Waiting for pickup...");
                    waiting.setStyle("-fx-font-style: italic; -fx-opacity: 0.6;");
                    setGraphic(waiting);
                } else {
                    Label tag = new Label(item);
                    tag.setStyle("-fx-font-weight: 700;");
                    setGraphic(tag);
                }
                setText(null);
            }
        });
    }

    private void refreshHistoryChipStyles(ToggleButton active) {
        for (ToggleButton btn : List.of(filterAllChip, filterPostedChip, filterClaimedChip, filterCancelledChip)) {
            btn.getStyleClass().remove("chip-btn-active");
            if (btn == active) {
                btn.getStyleClass().add("chip-btn-active");
            }
        }
    }

    @FXML
    public void applyHistoryFilters() {
        ToggleButton selected = filterPostedChip.isSelected() ? filterPostedChip
                : filterClaimedChip.isSelected() ? filterClaimedChip
                : filterCancelledChip.isSelected() ? filterCancelledChip
                : filterAllChip;
        refreshHistoryChipStyles(selected);

        String query = historySearchField.getText() == null ? "" : historySearchField.getText().trim().toLowerCase();
        List<FoodDonation> filtered = allDonorDonations.stream()
                .filter(d -> {
                    if (selected == filterPostedChip) return "Posted".equalsIgnoreCase(d.getStatus().getLabel());
                    if (selected == filterClaimedChip) return "Claimed".equalsIgnoreCase(d.getStatus().getLabel());
                    if (selected == filterCancelledChip) return "Cancelled".equalsIgnoreCase(d.getStatus().getLabel());
                    return true;
                })
                .filter(d -> query.isEmpty()
                        || (d.getFoodName() != null && d.getFoodName().toLowerCase().contains(query))
                        || (d.getReceiverName() != null && d.getReceiverName().toLowerCase().contains(query)))
                .toList();
        donationsTable.setItems(FXCollections.observableArrayList(filtered));
    }

    private void setupChipsAndLivePreview() {
        ToggleGroup typeGroup = new ToggleGroup();
        chipVeg.setToggleGroup(typeGroup);
        chipNonVeg.setToggleGroup(typeGroup);
        chipVegan.setToggleGroup(typeGroup);
        chipBakery.setToggleGroup(typeGroup);
        chipVeg.setSelected(true);
        refreshChipStyles(chipVeg);

        foodTypeChoice.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null) updatePreview();
        });
        foodNameField.textProperty().addListener((obs, o, n) -> updatePreview());
        servingsField.textProperty().addListener((obs, o, n) -> updatePreview());
        hoursValidCombo.valueProperty().addListener((obs, o, n) -> updatePreview());
        pickupWindowField.textProperty().addListener((obs, o, n) -> updatePreview());
        pickupAddressField.textProperty().addListener((obs, o, n) -> updatePreview());
        pickupAddressField.focusedProperty().addListener((obs, oldF, newF) -> {
            if (!newF) autoResolvePickupCoords();
        });
        pickupAddressField.setOnAction(e -> autoResolvePickupCoords());
        updatePreview();
    }

    private void autoResolvePickupCoords() {
        String addr = pickupAddressField.getText();
        if (addr == null || addr.trim().length() < 3) return;
        GeocodingUtil.geocodeAsync(addr).thenAccept(opt -> opt.ifPresent(loc ->
                javafx.application.Platform.runLater(() -> {
                    latField.setText(String.format("%.4f", loc.getLatitude()));
                    lngField.setText(String.format("%.4f", loc.getLongitude()));
                    updatePreview();
                })));
    }

    private void refreshChipStyles(ToggleButton active) {
        for (ToggleButton btn : List.of(chipVeg, chipNonVeg, chipVegan, chipBakery)) {
            btn.getStyleClass().remove("chip-btn-active");
            if (btn == active) {
                btn.getStyleClass().add("chip-btn-active");
            }
        }
    }

    private void updatePreview() {
        String name = foodNameField.getText();
        previewFoodNameLabel.setText((name == null || name.isBlank()) ? "Your Surplus Dish" : name.trim());

        FoodType ft = foodTypeChoice.getValue() != null ? foodTypeChoice.getValue() : FoodType.VEG;
        if (chipBakery.isSelected()) {
            previewTypeBadge.setText("◆ Bakery & Snacks");
            previewTypeBadge.setStyle("-fx-background-color: rgba(249,115,22,0.16); -fx-text-fill: #EA580C; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
        } else if (ft == FoodType.NON_VEG) {
            previewTypeBadge.setText("▲ Non-Vegetarian");
            previewTypeBadge.setStyle("-fx-background-color: rgba(239,68,68,0.16); -fx-text-fill: #DC2626; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
        } else if (ft == FoodType.VEGAN) {
            previewTypeBadge.setText("✦ Vegan");
            previewTypeBadge.setStyle("-fx-background-color: rgba(16,185,129,0.16); -fx-text-fill: #059669; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
        } else {
            previewTypeBadge.setText("● Vegetarian");
            previewTypeBadge.setStyle("-fx-background-color: rgba(16,185,129,0.16); -fx-text-fill: #059669; -fx-font-weight: 800; -fx-font-size: 11.5px; -fx-padding: 4 10; -fx-background-radius: 999;");
        }

        int servings = 0;
        try {
            if (servingsField.getText() != null && !servingsField.getText().isBlank()) {
                servings = Math.max(0, Integer.parseInt(servingsField.getText().trim()));
            }
        } catch (NumberFormatException ignored) {}
        previewServingsPill.setText(servings + " Servings");
        impactMealsLabel.setText(servings + " meals rescued");
        impactCo2Label.setText(String.format("~%.1f kg CO2 saved from landfill", servings * 2.5));

        String foodNameVal = (name == null || name.isBlank()) ? "General Meal" : name.trim();
        FoodType effectiveFt = chipBakery.isSelected() ? FoodType.VEG : ft;
        String effectiveDishName = chipBakery.isSelected() ? (foodNameVal + " bakery snack") : foodNameVal;
        double plat = parseDoubleSafe(latField.getText(), 12.9756);
        double plng = parseDoubleSafe(lngField.getText(), 77.6066);
        CompletableFuture.supplyAsync(() -> spoilageEngine.predictShelfLife(effectiveDishName, effectiveFt, plat, plng))
                .thenAccept(pred -> javafx.application.Platform.runLater(() -> {
                    long h = pred.safeMinutes() / 60;
                    long m = pred.safeMinutes() % 60;
                    previewExpiryPill.setText(String.format("Safe ~%dh %02dm @ %.1f°C", h, m, pred.ambientTempC()));
                }));

        String win = pickupWindowField.getText();
        previewWindowLabel.setText((win == null || win.isBlank()) ? "Not set yet" : win.trim());

        String addr = pickupAddressField.getText();
        previewAddressLabel.setText((addr == null || addr.isBlank()) ? "Enter pickup address..." : addr.trim());
    }

    private double parseDoubleSafe(String s, double def) {
        try { return (s == null || s.isBlank()) ? def : Double.parseDouble(s.trim()); }
        catch (NumberFormatException e) { return def; }
    }

    @FXML public void selectFoodChipVeg() { foodTypeChoice.setValue(FoodType.VEG); refreshChipStyles(chipVeg); updatePreview(); }
    @FXML public void selectFoodChipNonVeg() { foodTypeChoice.setValue(FoodType.NON_VEG); refreshChipStyles(chipNonVeg); updatePreview(); }
    @FXML public void selectFoodChipVegan() { foodTypeChoice.setValue(FoodType.VEGAN); refreshChipStyles(chipVegan); updatePreview(); }
    @FXML public void selectFoodChipBakery() {
        foodTypeChoice.setValue(FoodType.VEG);
        refreshChipStyles(chipBakery);
        if (notesField.getText() == null || notesField.getText().isBlank()) {
            notesField.setText("Category: Bakery & Snacks");
        }
        updatePreview();
    }

    @FXML public void presetQty25() { servingsField.setText("25"); }
    @FXML public void presetQty50() { servingsField.setText("50"); }
    @FXML public void presetQty100() { servingsField.setText("100"); }
    @FXML public void presetQty150() { servingsField.setText("150"); }

    @FXML public void presetHours2() { hoursValidCombo.setValue(2); }
    @FXML public void presetHours4() { hoursValidCombo.setValue(4); }
    @FXML public void presetHours6() { hoursValidCombo.setValue(6); }
    @FXML public void presetHours8() { hoursValidCombo.setValue(8); }

    @FXML public void presetWinNext2() { pickupWindowField.setText("Next 2 Hours"); }
    @FXML public void presetWinEvening() { pickupWindowField.setText("7:00 PM - 9:00 PM"); }
    @FXML public void presetWinNight() { pickupWindowField.setText("9:00 PM - 11:00 PM"); }

    @FXML
    public void handleOpenInGoogleMaps() {
        try {
            String query;
            if (latField.getText() != null && !latField.getText().isBlank()
                    && lngField.getText() != null && !lngField.getText().isBlank()) {
                double lat = ValidationUtil.parseCoordinate(latField.getText(), "Latitude", -90, 90);
                double lng = ValidationUtil.parseCoordinate(lngField.getText(), "Longitude", -180, 180);
                query = String.format("%.6f,%.6f", lat, lng);
            } else {
                ValidationUtil.requireNonBlank(pickupAddressField.getText(), "Pickup Address");
                query = URLEncoder.encode(pickupAddressField.getText().trim(), StandardCharsets.UTF_8);
            }
            String url = "https://www.google.com/maps/search/?api=1&query=" + query;
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Open URL: " + url);
            }
        } catch (Exception e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Could not open Google Maps: " + e.getMessage());
        }
    }

    @FXML
    public void handlePickOnMap() {
        MapViewController.setLocationCallback(loc -> {
            latField.setText(String.format("%.6f", loc.getLatitude()));
            lngField.setText(String.format("%.6f", loc.getLongitude()));
        });
        SceneNavigator.openModal("/fxml/map_view.fxml", "Pick Donation Location");
    }

    @FXML
    public void handlePostDonation() {
        formErrorLabel.setVisible(false);
        formErrorLabel.setManaged(false);
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;

        try {
            ValidationUtil.requireNonBlank(foodNameField.getText(), "Food Name");
            int servings = ValidationUtil.parsePositiveInt(servingsField.getText(), "Quantity Servings", FoodDonation.MAX_SERVINGS);
            ValidationUtil.requireNonBlank(pickupWindowField.getText(), "Pickup Window");
            ValidationUtil.requireNonBlank(pickupAddressField.getText(), "Pickup Address");
            double lat = ValidationUtil.parseCoordinate(latField.getText(), "Latitude", -90, 90);
            double lng = ValidationUtil.parseCoordinate(lngField.getText(), "Longitude", -180, 180);

            if (!safetyFreshCheck.isSelected() || !safetyPackedCheck.isSelected()) {
                throw new InvalidInputException("Please tick both food-safety checklist confirmations.");
            }

            LocalDateTime now = LocalDateTime.now();
            int hours = hoursValidCombo.getValue() != null ? hoursValidCombo.getValue() : 4;
            LocalDateTime bestBefore = bestBeforeDatePicker.getValue() != null
                    ? bestBeforeDatePicker.getValue().atTime(now.toLocalTime()).plusHours(hours)
                    : now.plusHours(hours);
            ValidationUtil.validateBestBefore(now, bestBefore);

            FoodDonation d = new FoodDonation();
            d.setDonorId(current.getId());
            d.setFoodName(foodNameField.getText());
            d.setFoodType(foodTypeChoice.getValue());
            d.setQuantityServings(servings);
            d.setPreparedTime(now);
            d.setBestBeforeTime(bestBefore);
            d.setPickupWindow(pickupWindowField.getText());
            d.setPickupAddress(pickupAddressField.getText());
            d.setLocation(new GeoLocation(lat, lng));
            d.setNotes(notesField.getText());
            d.setSafetyChecked(true);

            donationService.postDonation(d);
            ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Surplus food posted successfully!");
            clearForm();
            loadDonorDonations();
        } catch (InvalidInputException e) {
            formErrorLabel.setText(e.getMessage());
            formErrorLabel.setVisible(true);
            formErrorLabel.setManaged(true);
        } catch (Exception e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Error: " + e.getMessage());
        }
    }

    @FXML
    public void loadDonorDonations() {
        User current = SessionManager.getInstance().getCurrentUser();
        if (current == null) return;
        allDonorDonations.clear();
        allDonorDonations.addAll(donationService.getDonationsByDonor(current.getId()));

        int totalDrops = allDonorDonations.size();
        int totalServings = allDonorDonations.stream().mapToInt(FoodDonation::getQuantityServings).sum();
        int claimedCount = (int) allDonorDonations.stream()
                .filter(d -> "Claimed".equalsIgnoreCase(d.getStatus().getLabel())).count();

        kpiTotalDropsLabel.setText(String.valueOf(totalDrops));
        kpiServingsSharedLabel.setText(String.valueOf(totalServings));
        kpiMealsClaimedLabel.setText(String.valueOf(claimedCount));

        applyHistoryFilters();
        notificationsList.setItems(FXCollections.observableArrayList(notificationService.getUserNotifications(current.getId())));
    }

    @FXML
    public void handleCancelSelected() {
        FoodDonation selected = donationsTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), "Select a donation row first.");
            return;
        }
        try {
            donationService.cancelDonation(selected);
            ToastHelper.showInfo(SceneNavigator.getPrimaryStage(), "Donation #" + selected.getId() + " cancelled.");
            loadDonorDonations();
        } catch (InvalidInputException e) {
            ToastHelper.showError(SceneNavigator.getPrimaryStage(), e.getMessage());
        }
    }

    @FXML
    public void handleExportCsv() {
        List<FoodDonation> items = donationsTable.getItems();
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName("sharebite-donor-history.csv");
        File file = chooser.showSaveDialog(SceneNavigator.getPrimaryStage());
        if (file != null) {
            try {
                CsvUtil.exportToCsv(items, file.toPath());
                ToastHelper.showSuccess(SceneNavigator.getPrimaryStage(), "Exported CSV to " + file.getName());
            } catch (Exception e) {
                ToastHelper.showError(SceneNavigator.getPrimaryStage(), "CSV export failed: " + e.getMessage());
            }
        }
    }

    private void clearForm() {
        foodNameField.clear();
        servingsField.clear();
        pickupWindowField.clear();
        notesField.clear();
        safetyFreshCheck.setSelected(false);
        safetyPackedCheck.setSelected(false);
    }
}
