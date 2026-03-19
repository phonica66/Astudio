package example.com;

import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.awt.Desktop;
import java.math.BigDecimal;
import java.net.URI;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class AstudioApp extends Application {
    private static final String CONSENT_DOC_URL = "https://example.com/consent";
    private static final String STUDIO_INFO_URL = "https://example.com/studio-info";

    private static final LocalTime WORK_START = LocalTime.of(8, 0);
    private static final LocalTime WORK_END = LocalTime.of(18, 0);
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("H:mm");
    private static final Map<String, BigDecimal> DEFAULT_SERVICE_PRICES = buildDefaultServicePrices();

    private Stage stage;
    private Stage usersStage;
    private Stage profileStage;
    private Db db;
    private boolean darkTheme;
    private final Map<String, BigDecimal> servicePrices = new LinkedHashMap<>();

    public static void launchApp(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        db = new Db();
        db.init();
        db.ensureServiceCatalog(DEFAULT_SERVICE_PRICES);
        refreshServicePricesCache();

        stage.setTitle("Astudio - Система управления студией");
        stage.setMinWidth(960);
        stage.setMinHeight(680);
        stage.setResizable(true);
        showLogin();
        stage.show();
    }

    public Db getDb() {
        return db;
    }

    public void toggleTheme() {
        darkTheme = !darkTheme;
        applyTheme(stage == null ? null : stage.getScene());
        applyTheme(usersStage == null ? null : usersStage.getScene());
        applyTheme(profileStage == null ? null : profileStage.getScene());
    }

    public void showLogin() {
        if (profileStage != null) {
            profileStage.close();
            profileStage = null;
        }
        Scene scene = loadScene("/fxml/login.fxml", 980, 680);
        LoginController controller = (LoginController) scene.getUserData();
        controller.setApp(this);
        stage.setScene(scene);
    }

    public void showRegister() {
        Scene scene = loadScene("/fxml/register.fxml", 1120, 780);
        RegisterController controller = (RegisterController) scene.getUserData();
        controller.setApp(this);
        stage.setScene(scene);
    }

    public void showForgotPassword() {
        Scene scene = loadScene("/fxml/forgot-password.fxml", 1020, 720);
        ForgotPasswordController controller = (ForgotPasswordController) scene.getUserData();
        controller.setApp(this);
        stage.setScene(scene);
    }

    public void showDashboard(User user) {
        refreshServicePricesCache();
        if (user.getRole() == UserRole.ADMIN) {
            stage.setScene(createAdminScene());
            return;
        }
        if (user.getRole() == UserRole.MANAGER) {
            stage.setScene(createManagerScene(user));
            return;
        }
        stage.setScene(createUserScene(user));
    }

    public void openConsentDoc() {
        openExternalLink(CONSENT_DOC_URL);
    }

    public void openStudioInfo() {
        openExternalLink(STUDIO_INFO_URL);
    }

    private Scene createAdminScene() {
        refreshServicePricesCache();
        TableView<Appointment> table = new TableView<>();
        List<TableColumn<Appointment, ?>> adminColumns = new ArrayList<>();
        adminColumns.add(column("ID", "id", 70));
        adminColumns.add(column("Клиент", "clientName", 210));
        adminColumns.add(column("Телефон", "clientPhone", 150));
        adminColumns.add(column("Услуга", "service", 300));
        adminColumns.add(column("Дата", "date", 120));
        adminColumns.add(column("Время", "time", 90));
        adminColumns.add(priceColumn(120));
        adminColumns.add(statusColumn(140));
        adminColumns.add(createdColumn(170));
        table.getColumns().setAll(adminColumns);
        table.setPrefHeight(560);
        table.setPlaceholder(createTablePlaceholder("📅", "Нет записей", "Новые заявки появятся здесь."));
        refreshAppointments(table);

        Label info = createInfoLabel();

        Button approve = new Button("Принять");
        Button cancel = new Button("Отменить");
        Button attended = new Button("Клиент пришел");
        Button noShow = new Button("Не пришел");
        Button refresh = new Button("Обновить");
        Button users = new Button("Пользователи");

        applyPrimary(approve);
        applySecondary(cancel);
        applyPrimary(attended);
        applySecondary(noShow);
        applySecondary(refresh);
        applySecondary(users);

        approve.setOnAction(e -> updateAppointmentStatus(table, AppointmentStatus.APPROVED, info));
        cancel.setOnAction(e -> updateAppointmentStatus(table, AppointmentStatus.CANCELED, info));
        attended.setOnAction(e -> updateAppointmentStatus(table, AppointmentStatus.ATTENDED, info));
        noShow.setOnAction(e -> updateAppointmentStatus(table, AppointmentStatus.NO_SHOW, info));
        refresh.setOnAction(e -> {
            refreshServicePricesCache();
            refreshAppointments(table);
            info.setText("Список обновлен.");
        });
        users.setOnAction(e -> openUsersManagementWindow());

        FlowPane actions = new FlowPane(10, 10, approve, cancel, attended, noShow, refresh, users);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = createCard("Записи клиентов", table, actions, info);
        VBox.setVgrow(card, Priority.ALWAYS);

        VBox root = new VBox(16, createTopBar("Администратор", null, true), card);
        root.setPadding(new Insets(20));
        root.getStyleClass().addAll("app-root", "page-shell");
        return sceneWithStyles(root, 1360, 900);
    }

    private void openUsersManagementWindow() {
        if (usersStage != null) {
            usersStage.requestFocus();
            return;
        }

        usersStage = new Stage();
        usersStage.setTitle("Пользователи Astudio");
        usersStage.initOwner(stage);
        usersStage.initModality(Modality.NONE);
        usersStage.setMinWidth(1120);
        usersStage.setMinHeight(760);
        usersStage.setOnHidden(e -> usersStage = null);

        TextField searchField = new TextField();
        searchField.setPromptText("Поиск: ФИО, телефон");
        searchField.setPrefWidth(320);

        TableView<User> usersTable = new TableView<>();
        List<TableColumn<User, ?>> userColumns = new ArrayList<>();
        userColumns.add(column("ID", "id", 70));
        userColumns.add(column("ФИО", "fullName", 250));
        userColumns.add(column("Телефон", "phone", 150));
        userColumns.add(roleColumn(150));
        userColumns.add(userBlockColumn(220));
        usersTable.getColumns().setAll(userColumns);
        usersTable.setPrefHeight(280);
        usersTable.setPlaceholder(createTablePlaceholder("👤", "Пользователи не найдены", "Измените параметры поиска."));

        TableView<Appointment> historyTable = new TableView<>();
        List<TableColumn<Appointment, ?>> historyColumns = new ArrayList<>();
        historyColumns.add(column("Услуга", "service", 280));
        historyColumns.add(column("Дата", "date", 130));
        historyColumns.add(column("Время", "time", 90));
        historyColumns.add(statusColumn(160));
        historyColumns.add(createdColumn(170));
        historyTable.getColumns().setAll(historyColumns);
        historyTable.setPrefHeight(280);
        historyTable.setPlaceholder(createTablePlaceholder("🗂", "Нет истории услуг", "Выберите пользователя в верхней таблице."));

        Label info = createInfoLabel();
        TextField daysField = new TextField();
        daysField.setPromptText("Дней");
        daysField.setPrefWidth(90);

        Button find = new Button("Найти");
        Button reset = new Button("Сброс");
        Button blockForever = new Button("Блок навсегда");
        Button blockByDays = new Button("Блок на срок");
        Button unblock = new Button("Разблокировать");
        Button delete = new Button("Удалить");
        Button close = new Button("Закрыть");

        applySecondary(find);
        applySecondary(reset);
        applySecondary(blockForever);
        applySecondary(blockByDays);
        applySecondary(unblock);
        applySecondary(delete);
        applySecondary(close);

        Runnable reloadUsers = () -> usersTable.setItems(FXCollections.observableArrayList(db.listUsers(searchField.getText())));
        Runnable clearHistory = () -> historyTable.setItems(FXCollections.observableArrayList());

        find.setOnAction(e -> {
            reloadUsers.run();
            clearHistory.run();
        });
        reset.setOnAction(e -> {
            searchField.clear();
            reloadUsers.run();
            clearHistory.run();
            info.setText("");
        });
        close.setOnAction(e -> usersStage.close());

        usersTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, selected) -> {
            if (selected == null) {
                clearHistory.run();
                return;
            }
            historyTable.setItems(FXCollections.observableArrayList(db.listAppointmentsByUser(selected.getId())));
        });

        blockForever.setOnAction(e -> {
            User selected = usersTable.getSelectionModel().getSelectedItem();
            if (!validateSelectedUser(selected, info)) {
                return;
            }
            if (db.blockUserForever(selected.getId())) {
                reloadUsers.run();
                info.setText("Пользователь заблокирован навсегда.");
            } else {
                info.setText("Не удалось заблокировать пользователя.");
            }
        });

        blockByDays.setOnAction(e -> {
            User selected = usersTable.getSelectionModel().getSelectedItem();
            if (!validateSelectedUser(selected, info)) {
                return;
            }
            int days;
            try {
                days = Integer.parseInt(trim(daysField));
            } catch (Exception ex) {
                info.setText("Введите число дней.");
                return;
            }
            if (days <= 0) {
                info.setText("Срок блокировки должен быть больше 0.");
                return;
            }
            if (db.blockUserUntil(selected.getId(), LocalDateTime.now().plusDays(days))) {
                reloadUsers.run();
                info.setText("Пользователь заблокирован на " + days + " дн.");
            } else {
                info.setText("Не удалось заблокировать пользователя.");
            }
        });
        unblock.setOnAction(e -> {
            User selected = usersTable.getSelectionModel().getSelectedItem();
            if (!validateSelectedUser(selected, info)) {
                return;
            }
            if (db.unblockUser(selected.getId())) {
                reloadUsers.run();
                info.setText("Пользователь разблокирован.");
            } else {
                info.setText("Не удалось разблокировать пользователя.");
            }
        });

        delete.setOnAction(e -> {
            User selected = usersTable.getSelectionModel().getSelectedItem();
            if (!validateSelectedUser(selected, info)) {
                return;
            }
            if (db.deleteUser(selected.getId())) {
                reloadUsers.run();
                clearHistory.run();
                info.setText("Пользователь удален.");
            } else {
                info.setText("Не удалось удалить пользователя.");
            }
        });

        HBox searchRow = new HBox(10, searchField, find, reset);
        searchRow.setAlignment(Pos.CENTER_LEFT);
        FlowPane actionRow = new FlowPane(10, 10, blockForever, daysField, blockByDays, unblock, delete, close);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        VBox usersCard = createCard("Список пользователей", searchRow, usersTable, actionRow, info);
        VBox historyCard = createCard("История услуг выбранного пользователя", historyTable);

        VBox root = new VBox(16, createTopBar("Пользователи", null, false), usersCard, historyCard);
        root.setPadding(new Insets(18));
        root.getStyleClass().addAll("app-root", "page-shell");

        usersStage.setScene(sceneWithStyles(root, 1240, 860));
        usersStage.show();
        reloadUsers.run();
    }

    private Scene createManagerScene(User manager) {
        refreshServicePricesCache();

        TableView<Product> products = new TableView<>();
        List<TableColumn<Product, ?>> productColumns = new ArrayList<>();
        productColumns.add(column("Продукт", "name", 320));
        productColumns.add(column("Остаток", "quantity", 120));
        products.getColumns().setAll(productColumns);
        products.setPrefHeight(260);
        products.setPlaceholder(createTablePlaceholder("📦", "Склад пуст", "Добавьте первую закупку ниже."));
        refreshProducts(products);

        TextField productField = new TextField();
        productField.setPromptText("Название продукта");
        TextField qtyField = new TextField();
        qtyField.setPromptText("Количество");
        qtyField.setPrefWidth(110);
        TextField expenseField = new TextField();
        expenseField.setPromptText("Сумма расхода");
        expenseField.setPrefWidth(140);
        TextField noteField = new TextField();
        noteField.setPromptText("Комментарий");
        noteField.setPrefWidth(220);

        Label info = createInfoLabel();

        TableView<Transaction> txTable = new TableView<>();
        List<TableColumn<Transaction, ?>> txColumns = new ArrayList<>();
        txColumns.add(column("ID", "id", 70));
        txColumns.add(txTypeColumn(120));
        txColumns.add(txAmountColumn(140));
        txColumns.add(column("Комментарий", "note", 380));
        txColumns.add(txDateColumn(170));
        txTable.getColumns().setAll(txColumns);
        txTable.setPrefHeight(280);
        txTable.setPlaceholder(createTablePlaceholder("💳", "Операций пока нет", "Доходы и расходы появятся после действий."));

        Label income = new Label();
        Label expense = new Label();
        Label profit = new Label();
        income.getStyleClass().add("metric");
        expense.getStyleClass().add("metric");
        profit.getStyleClass().add("metric");

        Button addExpense = new Button("Добавить закупку");
        Button refresh = new Button("Обновить");
        applyPrimary(addExpense);
        applySecondary(refresh);

        addExpense.setOnAction(e -> {
            String product = trim(productField);
            String qtyRaw = trim(qtyField);
            String expenseRaw = trim(expenseField).replace(',', '.');
            if (product.isBlank() || qtyRaw.isBlank() || expenseRaw.isBlank()) {
                info.setText("Заполните продукт, количество и сумму.");
                return;
            }
            int qty;
            BigDecimal amount;
            try {
                qty = Integer.parseInt(qtyRaw);
                amount = new BigDecimal(expenseRaw);
            } catch (Exception ex) {
                info.setText("Некорректные числовые значения.");
                return;
            }
            if (qty <= 0 || amount.compareTo(BigDecimal.ZERO) <= 0) {
                info.setText("Количество и сумма должны быть > 0.");
                return;
            }
            db.upsertProduct(product, qty);
            db.addTransaction("EXPENSE", amount, trim(noteField));
            productField.clear();
            qtyField.clear();
            expenseField.clear();
            noteField.clear();
            refreshProducts(products);
            refreshFinancial(income, expense, profit, txTable);
            info.setText("Закупка добавлена.");
        });

        refresh.setOnAction(e -> {
            refreshProducts(products);
            refreshFinancial(income, expense, profit, txTable);
            info.setText("Данные обновлены.");
        });

        refreshFinancial(income, expense, profit, txTable);

        FlowPane expenseRow = new FlowPane(10, 10, productField, qtyField, expenseField, noteField, addExpense, refresh);
        expenseRow.setAlignment(Pos.CENTER_LEFT);

        VBox stockCard = createCard("Склад", products, expenseRow, info);
        VBox operationCard = createCard("Операции", txTable, income, expense, profit);

        TableView<ServicePrice> prices = new TableView<>();
        List<TableColumn<ServicePrice, ?>> priceColumns = new ArrayList<>();
        priceColumns.add(column("Услуга", "name", 420));
        TableColumn<ServicePrice, String> priceCol = new TableColumn<>("Цена");
        priceCol.setCellValueFactory(v -> new SimpleStringProperty(formatMoney(v.getValue().getPrice())));
        priceCol.setPrefWidth(140);
        priceColumns.add(priceCol);
        prices.getColumns().setAll(priceColumns);
        prices.setPrefHeight(280);
        prices.setPlaceholder(createTablePlaceholder("🧾", "Прайс пуст", "Добавьте услуги в список."));
        prices.setItems(FXCollections.observableArrayList(db.listServicePrices()));

        TextField serviceNameField = new TextField();
        serviceNameField.setPromptText("Название услуги");
        serviceNameField.setPrefWidth(300);

        TextField servicePriceField = new TextField();
        servicePriceField.setPromptText("Цена");
        servicePriceField.setPrefWidth(120);

        Label priceInfo = createInfoLabel();

        Button addService = new Button("Создать услугу");
        Button saveService = new Button("Сохранить изменения");
        Button clearForm = new Button("Очистить");
        Button refreshPrice = new Button("Обновить прайс");
        applyPrimary(addService);
        applySecondary(saveService);
        applySecondary(clearForm);
        applySecondary(refreshPrice);

        Runnable reloadPriceTable = () -> prices.setItems(FXCollections.observableArrayList(db.listServicePrices()));
        Runnable clearPriceForm = () -> {
            prices.getSelectionModel().clearSelection();
            serviceNameField.clear();
            servicePriceField.clear();
        };

        prices.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, selected) -> {
            if (selected == null) {
                return;
            }
            serviceNameField.setText(selected.getName());
            servicePriceField.setText(selected.getPrice() == null ? "" : selected.getPrice().stripTrailingZeros().toPlainString());
        });

        addService.setOnAction(e -> {
            String serviceName = trim(serviceNameField);
            if (serviceName.isBlank()) {
                priceInfo.setText("Введите название услуги.");
                return;
            }
            if (serviceName.length() > 180) {
                priceInfo.setText("Название услуги слишком длинное (до 180 символов).");
                return;
            }
            BigDecimal servicePrice = parsePositivePrice(trim(servicePriceField), priceInfo);
            if (servicePrice == null) {
                return;
            }
            if (!db.createServicePrice(serviceName, servicePrice)) {
                priceInfo.setText("Услуга с таким названием уже существует.");
                return;
            }
            refreshServicePricesCache();
            reloadPriceTable.run();
            clearPriceForm.run();
            priceInfo.setText("Новая услуга добавлена в прайс.");
        });

        saveService.setOnAction(e -> {
            ServicePrice selected = prices.getSelectionModel().getSelectedItem();
            if (selected == null) {
                priceInfo.setText("Выберите услугу в таблице для редактирования.");
                return;
            }
            String serviceName = trim(serviceNameField);
            if (serviceName.isBlank()) {
                priceInfo.setText("Введите название услуги.");
                return;
            }
            if (serviceName.length() > 180) {
                priceInfo.setText("Название услуги слишком длинное (до 180 символов).");
                return;
            }
            BigDecimal servicePrice = parsePositivePrice(trim(servicePriceField), priceInfo);
            if (servicePrice == null) {
                return;
            }
            if (!db.updateServicePrice(selected.getId(), serviceName, servicePrice)) {
                priceInfo.setText("Не удалось сохранить изменения. Возможно, имя услуги уже занято.");
                return;
            }
            refreshServicePricesCache();
            reloadPriceTable.run();
            clearPriceForm.run();
            priceInfo.setText("Прайс обновлен.");
        });

        clearForm.setOnAction(e -> {
            clearPriceForm.run();
            priceInfo.setText("");
        });

        refreshPrice.setOnAction(e -> {
            refreshServicePricesCache();
            reloadPriceTable.run();
            priceInfo.setText("Прайс обновлен.");
        });

        FlowPane priceActions = new FlowPane(10, 10, serviceNameField, servicePriceField, addService, saveService, clearForm, refreshPrice);
        priceActions.setAlignment(Pos.CENTER_LEFT);

        VBox priceCard = createCard("Прайс", prices, priceActions, priceInfo);

        HBox bottom = new HBox(16, operationCard, priceCard);
        HBox.setHgrow(operationCard, Priority.ALWAYS);
        HBox.setHgrow(priceCard, Priority.ALWAYS);
        operationCard.setMaxWidth(Double.MAX_VALUE);
        priceCard.setMaxWidth(Double.MAX_VALUE);

        HBox footer = new HBox(logoutButton());
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(16, createTopBar("Менеджер", manager, false), stockCard, bottom, footer);
        root.setPadding(new Insets(20));
        root.getStyleClass().addAll("app-root", "page-shell");

        return sceneWithStyles(root, 1360, 900);
    }

    private Scene createUserScene(User user) {
        refreshServicePricesCache();
        User actual = db.findUserById(user.getId());
        if (actual == null) {
            showLogin();
            return stage.getScene();
        }

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(createBookingTab(actual), createHistoryTab(actual));

        HBox footer = new HBox(logoutButton());
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(16, createTopBar("Astudio", actual, false, () -> openUserProfileWindow(actual)), tabs, footer);
        root.setPadding(new Insets(20));
        root.getStyleClass().addAll("app-root", "page-shell");
        return sceneWithStyles(root, 1260, 900);
    }

    private void openUserProfileWindow(User user) {
        if (user == null) {
            return;
        }
        if (profileStage != null) {
            profileStage.requestFocus();
            return;
        }

        profileStage = new Stage();
        profileStage.setTitle("Личный кабинет");
        profileStage.initOwner(stage);
        profileStage.initModality(Modality.NONE);
        profileStage.setMinWidth(900);
        profileStage.setMinHeight(640);
        profileStage.setOnHidden(e -> profileStage = null);

        HBox closeRow = new HBox(closeProfileButton());
        closeRow.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(16, createTopBar("Личный кабинет", user, false), createProfileContent(user), closeRow);
        root.setPadding(new Insets(20));
        root.getStyleClass().addAll("app-root", "page-shell");

        profileStage.setScene(sceneWithStyles(root, 980, 700));
        profileStage.show();
    }

    private Tab createBookingTab(User user) {
        refreshServicePricesCache();
        ComboBox<String> serviceBox = new ComboBox<>();
        serviceBox.getItems().setAll(servicePrices.keySet());
        serviceBox.setPromptText("Услуга");
        serviceBox.setMaxWidth(Double.MAX_VALUE);

        Label priceLabel = new Label("Цена: -");
        priceLabel.getStyleClass().add("price-label");

        DatePicker datePicker = new DatePicker(LocalDate.now());
        datePicker.setMaxWidth(Double.MAX_VALUE);
        datePicker.setDayCellFactory(picker -> new DateCell() {
            @Override
            public void updateItem(LocalDate item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setDisable(false);
                    return;
                }
                LocalDate today = LocalDate.now();
                setDisable(item.isBefore(today) || item.isAfter(today.plusMonths(2)));
            }
        });

        TextField timeField = new TextField();
        timeField.setPromptText("Время (HH:mm)");
        timeField.setMaxWidth(Double.MAX_VALUE);

        Label rules = new Label("Доступное время: 08:00–18:00. Между записями интервал не менее 1.5 часа.");
        rules.getStyleClass().add("muted-text");
        Label info = createInfoLabel();

        serviceBox.valueProperty().addListener((obs, oldVal, service) -> {
            BigDecimal price = resolveServicePrice(service);
            priceLabel.setText(price == null ? "Цена: -" : "Цена: " + formatMoney(price));
        });

        Button book = new Button("Записаться");
        Button clear = new Button("Очистить");
        applyPrimary(book);
        applySecondary(clear);
        HBox buttons = new HBox(10, book, clear);
        buttons.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(book, Priority.ALWAYS);
        HBox.setHgrow(clear, Priority.ALWAYS);
        book.setMaxWidth(Double.MAX_VALUE);
        clear.setMaxWidth(Double.MAX_VALUE);
        if (serviceBox.getItems().isEmpty()) {
            book.setDisable(true);
            info.setText("Прайс пока пуст. Обратитесь к менеджеру для добавления услуги.");
        }

        book.setOnAction(e -> {
            String service = serviceBox.getValue();
            LocalDate date = datePicker.getValue();
            String timeRaw = trim(timeField);
            if (service == null || date == null || timeRaw.isBlank()) {
                info.setText("Выберите услугу, дату и время.");
                return;
            }
            BigDecimal selectedPrice = resolveServicePrice(service);
            if (selectedPrice == null) {
                info.setText("Для выбранной услуги не задана цена. Обратитесь к менеджеру.");
                return;
            }
            if (date.isBefore(LocalDate.now())) {
                info.setText("Нельзя записаться на прошедшую дату.");
                return;
            }
            if (date.isAfter(LocalDate.now().plusMonths(2))) {
                info.setText("Можно записаться максимум на 2 месяца вперед.");
                return;
            }
            LocalTime time;
            try {
                time = LocalTime.parse(timeRaw.replace('.', ':'), TIME_FMT);
            } catch (DateTimeParseException ex) {
                info.setText("Неверный формат времени. Используйте HH:mm.");
                return;
            }
            if (time.isBefore(WORK_START) || time.isAfter(WORK_END)) {
                info.setText("Студия работает с 08:00 до 18:00.");
                return;
            }
            try {
                db.createAppointment(user.getId(), service, Date.valueOf(date), time.format(TIME_FMT), AppointmentStatus.PENDING);
                info.setText("Запись создана: " + DATE_FMT.format(date) + " " + time.format(TIME_FMT));
            } catch (IllegalStateException ex) {
                info.setText(ex.getMessage());
            }
        });

        clear.setOnAction(e -> {
            serviceBox.getSelectionModel().clearSelection();
            datePicker.setValue(LocalDate.now());
            timeField.clear();
            priceLabel.setText("Цена: -");
            info.setText("");
        });
        VBox bookingCard = createCard("Запись на услугу", serviceBox, priceLabel, datePicker, timeField, rules, buttons, info);
        bookingCard.setMaxWidth(520);

        StackPane pane = new StackPane(bookingCard);
        pane.setPadding(new Insets(10));
        return new Tab("Запись", pane);
    }

    private Node createProfileContent(User user) {
        User actual = db.findUserById(user.getId());
        if (actual == null) {
            actual = user;
        }

        Label fullName = new Label(actual.getFullName());
        fullName.getStyleClass().add("profile-name");
        Label phone = new Label("Телефон: " + safe(actual.getPhone()));
        Label created = new Label("Дата регистрации: " + formatDateTime(actual.getCreatedAt()));
        Label passwordInfo = new Label(passwordInfo(actual));
        phone.getStyleClass().add("muted-text");
        created.getStyleClass().add("muted-text");
        passwordInfo.getStyleClass().add("muted-text");

        VBox profileCard = createCard("Данные пользователя", fullName, phone, created, passwordInfo);

        PasswordField current = new PasswordField();
        current.setPromptText("Текущий пароль");
        PasswordField next = new PasswordField();
        next.setPromptText("Новый пароль");
        PasswordField confirm = new PasswordField();
        confirm.setPromptText("Подтвердите новый пароль");

        Label info = createInfoLabel();
        Button change = new Button("Сменить пароль");
        applyPrimary(change);
        change.setMaxWidth(Double.MAX_VALUE);

        User finalActual = actual;
        change.setOnAction(e -> {
            if (current.getText().isBlank() || next.getText().isBlank() || confirm.getText().isBlank()) {
                info.setText("Заполните все поля для смены пароля.");
                return;
            }
            if (next.getText().length() < 6) {
                info.setText("Новый пароль должен быть не короче 6 символов.");
                return;
            }
            if (!next.getText().equals(confirm.getText())) {
                info.setText("Новые пароли не совпадают.");
                return;
            }
            boolean ok = db.updatePasswordByUserIdWithCurrent(finalActual.getId(), current.getText(), next.getText());
            if (!ok) {
                info.setText("Текущий пароль неверный.");
                return;
            }
            current.clear();
            next.clear();
            confirm.clear();
            info.setText("Пароль обновлен.");
            User updated = db.findUserById(finalActual.getId());
            if (updated != null) {
                passwordInfo.setText(passwordInfo(updated));
            }
        });

        VBox changeCard = createCard("Смена пароля", current, next, confirm, change, info);

        HBox content = new HBox(16, profileCard, changeCard);
        HBox.setHgrow(profileCard, Priority.ALWAYS);
        HBox.setHgrow(changeCard, Priority.ALWAYS);
        profileCard.setMaxWidth(Double.MAX_VALUE);
        changeCard.setMaxWidth(Double.MAX_VALUE);

        ScrollPane pane = new ScrollPane(content);
        pane.setFitToWidth(true);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setPadding(new Insets(10));
        return pane;
    }

    private Tab createHistoryTab(User user) {
        TableView<Appointment> history = new TableView<>();
        List<TableColumn<Appointment, ?>> userHistoryColumns = new ArrayList<>();
        userHistoryColumns.add(column("Услуга", "service", 350));
        userHistoryColumns.add(column("Дата", "date", 130));
        userHistoryColumns.add(column("Время", "time", 100));
        userHistoryColumns.add(priceColumn(130));
        userHistoryColumns.add(statusColumn(160));
        userHistoryColumns.add(createdColumn(180));
        history.getColumns().setAll(userHistoryColumns);
        history.setPrefHeight(560);
        history.setPlaceholder(createTablePlaceholder("📭", "Нет записей", "Здесь появится история ваших посещений."));
        history.setItems(FXCollections.observableArrayList(db.listAppointmentsByUser(user.getId())));

        Button refresh = new Button("Обновить историю");
        applySecondary(refresh);
        refresh.setOnAction(e -> history.setItems(FXCollections.observableArrayList(db.listAppointmentsByUser(user.getId()))));

        VBox card = createCard("История услуг", history, refresh);
        card.setPadding(new Insets(10));
        return new Tab("История", card);
    }

    private void refreshAppointments(TableView<Appointment> table) {
        table.setItems(FXCollections.observableArrayList(db.listAppointmentsWithClient()));
    }

    private void refreshProducts(TableView<Product> table) {
        table.setItems(FXCollections.observableArrayList(db.listProducts()));
    }

    private void refreshServicePricesCache() {
        if (db == null) {
            return;
        }
        servicePrices.clear();
        for (ServicePrice item : db.listServicePrices()) {
            if (item == null || item.getName() == null || item.getName().isBlank() || item.getPrice() == null) {
                continue;
            }
            servicePrices.put(item.getName(), item.getPrice());
        }
    }

    private BigDecimal resolveServicePrice(String serviceName) {
        if (serviceName == null || serviceName.isBlank()) {
            return null;
        }
        BigDecimal fromCache = servicePrices.get(serviceName);
        if (fromCache != null) {
            return fromCache;
        }
        if (db == null) {
            return null;
        }
        BigDecimal fromDb = db.findServicePrice(serviceName);
        if (fromDb != null) {
            servicePrices.put(serviceName, fromDb);
        }
        return fromDb;
    }

    private BigDecimal parsePositivePrice(String rawPrice, Label info) {
        if (rawPrice == null || rawPrice.isBlank()) {
            info.setText("Введите цену услуги.");
            return null;
        }
        try {
            BigDecimal price = new BigDecimal(rawPrice.replace(',', '.'));
            if (price.compareTo(BigDecimal.ZERO) <= 0) {
                info.setText("Цена должна быть больше 0.");
                return null;
            }
            return price;
        } catch (Exception ex) {
            info.setText("Некорректная цена. Используйте число, например 1200 или 1200.50.");
            return null;
        }
    }

    private void refreshFinancial(Label income, Label expense, Label profit, TableView<Transaction> txTable) {
        BigDecimal inc = db.sumTransactions("INCOME");
        BigDecimal exp = db.sumTransactions("EXPENSE");
        BigDecimal pr = inc.subtract(exp);
        income.setText("Доходы: " + formatMoney(inc));
        expense.setText("Расходы: " + formatMoney(exp));
        profit.setText("Прибыль: " + formatMoney(pr));
        txTable.setItems(FXCollections.observableArrayList(db.listTransactions()));
    }

    private void updateAppointmentStatus(TableView<Appointment> table, AppointmentStatus status, Label info) {
        Appointment selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            info.setText("Выберите запись.");
            return;
        }

        if (status == AppointmentStatus.ATTENDED) {
            BigDecimal amount = resolveServicePrice(selected.getService());
            if (amount == null) {
                info.setText("Для услуги не задана цена в прайсе.");
                return;
            }
            boolean added = db.markAttendedWithIncome(selected.getId(), selected.getService(), amount);
            if (added) {
                info.setText("Отмечено: клиент пришел. Доход " + formatMoney(amount) + " добавлен.");
            } else {
                info.setText("Статус обновлен. Доход ранее уже был учтен.");
            }
        } else {
            db.updateAppointmentStatus(selected.getId(), status);
            info.setText("Статус обновлен.");
        }

        refreshAppointments(table);
    }

    private Scene loadScene(String fxmlPath, double width, double height) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlPath));
            Parent root = loader.load();
            Scene scene = sceneWithStyles(root, width, height);
            scene.setUserData(loader.getController());
            return scene;
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось открыть экран " + fxmlPath, e);
        }
    }

    private Scene sceneWithStyles(Parent root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/styles.css")).toExternalForm());
        applyTheme(scene);
        return scene;
    }

    private void applyTheme(Scene scene) {
        if (scene == null || scene.getRoot() == null) {
            return;
        }
        scene.getRoot().getStyleClass().removeAll("theme-light", "theme-dark");
        scene.getRoot().getStyleClass().add(darkTheme ? "theme-dark" : "theme-light");
        scene.getRoot().lookupAll(".theme-toggle").forEach(node -> {
            if (node instanceof Button button) {
                button.setText(darkTheme ? "☀" : "☾");
            }
        });
    }

    private HBox createTopBar(String title, User user, boolean withLogout) {
        return createTopBar(title, user, withLogout, null);
    }

    private HBox createTopBar(String title, User user, boolean withLogout, Runnable onUserClick) {
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("top-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10);
        actions.getStyleClass().add("top-actions");
        if (user != null) {
            if (onUserClick == null) {
                actions.getChildren().add(createAvatarChip(user));
            } else {
                actions.getChildren().add(createAvatarChipButton(user, onUserClick));
            }
        }
        actions.getChildren().add(themeToggleButton());
        if (withLogout) {
            Button logout = logoutButton();
            logout.getStyleClass().add("top-action-btn");
            actions.getChildren().add(logout);
        }
        HBox bar = new HBox(12, titleLabel, spacer, actions);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("top-bar");
        return bar;
    }

    private HBox createAvatarChip(User user) {
        Label initials = new Label(initials(user == null ? null : user.getFullName()));
        initials.getStyleClass().add("avatar-initials");
        Label name = new Label(user == null ? "Пользователь" : safe(user.getFullName()));
        name.getStyleClass().add("avatar-name");
        HBox chip = new HBox(8, initials, name);
        chip.setAlignment(Pos.CENTER_LEFT);
        chip.getStyleClass().add("avatar-chip");
        return chip;
    }

    private Button createAvatarChipButton(User user, Runnable onUserClick) {
        Button button = new Button();
        button.setGraphic(createAvatarChip(user));
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        button.getStyleClass().add("avatar-chip-btn");
        button.setOnAction(e -> onUserClick.run());
        return button;
    }

    private String initials(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "U";
        }
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isBlank()) {
                sb.append(Character.toUpperCase(part.charAt(0)));
            }
            if (sb.length() == 2) {
                break;
            }
        }
        if (sb.length() == 0) {
            return "U";
        }
        return sb.toString();
    }

    private Button themeToggleButton() {
        Button button = new Button(darkTheme ? "☀" : "☾");
        button.getStyleClass().addAll("theme-toggle", "top-icon");
        button.setOnAction(e -> toggleTheme());
        return button;
    }

    private VBox createCard(String title, Node... children) {
        VBox card = new VBox(12);
        card.getStyleClass().add("card");
        if (title != null && !title.isBlank()) {
            Label label = new Label(title);
            label.getStyleClass().add("card-title");
            card.getChildren().add(label);
        }
        card.getChildren().addAll(children);
        return card;
    }

    private Label createInfoLabel() {
        Label label = new Label();
        label.setWrapText(true);
        label.getStyleClass().add("info-text");
        return label;
    }

    private VBox createTablePlaceholder(String icon, String title, String subtitle) {
        Label iconLabel = new Label(icon);
        iconLabel.getStyleClass().add("empty-icon");
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("empty-title");
        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.getStyleClass().add("empty-subtitle");
        subtitleLabel.setWrapText(true);
        subtitleLabel.setMaxWidth(280);
        VBox placeholder = new VBox(6, iconLabel, titleLabel, subtitleLabel);
        placeholder.setAlignment(Pos.CENTER);
        placeholder.getStyleClass().add("empty-state");
        return placeholder;
    }

    private Button logoutButton() {
        Button button = new Button("Выйти");
        applySecondary(button);
        button.setOnAction(e -> showLogin());
        return button;
    }

    private Button closeProfileButton() {
        Button button = new Button("Закрыть");
        applySecondary(button);
        button.setOnAction(e -> {
            if (profileStage != null) {
                profileStage.close();
            }
        });
        return button;
    }

    private void applyPrimary(Button button) {
        button.getStyleClass().remove("secondary-btn");
        if (!button.getStyleClass().contains("primary-btn")) {
            button.getStyleClass().add("primary-btn");
        }
    }

    private void applySecondary(Button button) {
        button.getStyleClass().remove("primary-btn");
        if (!button.getStyleClass().contains("secondary-btn")) {
            button.getStyleClass().add("secondary-btn");
        }
    }

    private boolean validateSelectedUser(User selected, Label info) {
        if (selected == null) {
            info.setText("Выберите пользователя.");
            return false;
        }
        if (selected.getRole() != UserRole.USER) {
            info.setText("Доступно только для клиентских аккаунтов.");
            return false;
        }
        return true;
    }

    private void openExternalLink(String url) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(new URI(url));
            }
        } catch (Exception ignored) {
        }
    }

    private String trim(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private String formatMoney(BigDecimal amount) {
        if (amount == null) {
            return "-";
        }
        return amount.stripTrailingZeros().toPlainString() + " руб.";
    }

    private String formatDateTime(LocalDateTime value) {
        if (value == null) {
            return "-";
        }
        return DATE_TIME_FMT.format(value);
    }

    private String statusToRu(String status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case "PENDING" -> "В ожидании";
            case "APPROVED" -> "Подтверждено";
            case "CANCELED" -> "Отменено";
            case "ATTENDED" -> "Завершено";
            case "NO_SHOW" -> "Не пришел";
            default -> status;
        };
    }

    private String statusStyleClass(String status) {
        if (status == null) {
            return "status-pending";
        }
        return switch (status) {
            case "APPROVED" -> "status-approved";
            case "CANCELED" -> "status-canceled";
            case "ATTENDED" -> "status-attended";
            case "NO_SHOW" -> "status-no-show";
            default -> "status-pending";
        };
    }

    private String roleToRu(UserRole role) {
        if (role == null) {
            return "-";
        }
        return switch (role) {
            case USER -> "Пользователь";
            case ADMIN -> "Администратор";
            case MANAGER -> "Менеджер";
        };
    }

    private String userBlockText(User user) {
        if (user == null) {
            return "-";
        }
        if (user.isBlockedPermanent()) {
            return "Заблокирован навсегда";
        }
        if (user.getBlockedUntil() != null && user.getBlockedUntil().isAfter(LocalDateTime.now())) {
            return "Блок до " + DATE_TIME_FMT.format(user.getBlockedUntil());
        }
        return "Активен";
    }

    private String passwordInfo(User user) {
        if (user == null || user.getPasswordChangedAt() == null || user.getCreatedAt() == null) {
            return "Пароль: нет данных";
        }
        if (!user.getPasswordChangedAt().isAfter(user.getCreatedAt())) {
            return "Пароль не менялся с регистрации";
        }
        Duration duration = Duration.between(user.getPasswordChangedAt(), LocalDateTime.now());
        long days = duration.toDays();
        if (days > 0) {
            return "Пароль изменен: " + days + " дн. назад";
        }
        long hours = Math.max(1, duration.toHours());
        return "Пароль изменен: " + hours + " ч. назад";
    }

    private <T> TableColumn<T, Object> column(String title, String property, double width) {
        TableColumn<T, Object> col = new TableColumn<>(title);
        col.setCellValueFactory(new PropertyValueFactory<>(property));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Appointment, String> priceColumn(double width) {
        TableColumn<Appointment, String> col = new TableColumn<>("Цена");
        col.setCellValueFactory(v -> new SimpleStringProperty(formatMoney(resolveServicePrice(v.getValue().getService()))));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Appointment, String> statusColumn(double width) {
        TableColumn<Appointment, String> col = new TableColumn<>("Статус");
        col.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().getStatus()));
        col.setCellFactory(column -> new TableCell<>() {
            private final Label chip = new Label();

            {
                chip.getStyleClass().add("status-pill");
            }

            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                chip.setText(statusToRu(status));
                chip.getStyleClass().removeAll("status-pending", "status-approved", "status-canceled", "status-attended", "status-no-show");
                chip.getStyleClass().add(statusStyleClass(status));
                setText(null);
                setGraphic(chip);
            }
        });
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Appointment, String> createdColumn(double width) {
        TableColumn<Appointment, String> col = new TableColumn<>("Создано");
        col.setCellValueFactory(v -> new SimpleStringProperty(formatTimestamp(v.getValue().getCreatedAt())));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<User, String> roleColumn(double width) {
        TableColumn<User, String> col = new TableColumn<>("Роль");
        col.setCellValueFactory(v -> new SimpleStringProperty(roleToRu(v.getValue().getRole())));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<User, String> userBlockColumn(double width) {
        TableColumn<User, String> col = new TableColumn<>("Блокировка");
        col.setCellValueFactory(v -> new SimpleStringProperty(userBlockText(v.getValue())));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Transaction, String> txTypeColumn(double width) {
        TableColumn<Transaction, String> col = new TableColumn<>("Тип");
        col.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().getType()));
        col.setCellFactory(column -> new TableCell<>() {
            private final Label chip = new Label();

            {
                chip.getStyleClass().add("type-pill");
            }

            @Override
            protected void updateItem(String type, boolean empty) {
                super.updateItem(type, empty);
                if (empty || type == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                chip.getStyleClass().removeAll("tx-income", "tx-expense");
                if ("INCOME".equals(type)) {
                    chip.setText("Доход");
                    chip.getStyleClass().add("tx-income");
                } else if ("EXPENSE".equals(type)) {
                    chip.setText("Расход");
                    chip.getStyleClass().add("tx-expense");
                } else {
                    chip.setText(type);
                }
                setText(null);
                setGraphic(chip);
            }
        });
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Transaction, String> txAmountColumn(double width) {
        TableColumn<Transaction, String> col = new TableColumn<>("Сумма");
        col.setCellValueFactory(v -> new SimpleStringProperty(formatMoney(v.getValue().getAmount())));
        col.setPrefWidth(width);
        return col;
    }

    private TableColumn<Transaction, String> txDateColumn(double width) {
        TableColumn<Transaction, String> col = new TableColumn<>("Дата");
        col.setCellValueFactory(v -> new SimpleStringProperty(formatTimestamp(v.getValue().getCreatedAt())));
        col.setPrefWidth(width);
        return col;
    }

    private String formatTimestamp(Timestamp ts) {
        if (ts == null) {
            return "-";
        }
        return DATE_TIME_FMT.format(ts.toLocalDateTime());
    }

    private static Map<String, BigDecimal> buildDefaultServicePrices() {
        Map<String, BigDecimal> prices = new LinkedHashMap<>();
        prices.put("Усики/подбородок", BigDecimal.valueOf(300));
        prices.put("Подмышки", BigDecimal.valueOf(300));
        prices.put("Бикини классическое", BigDecimal.valueOf(900));
        prices.put("Бикини глубокое", BigDecimal.valueOf(1300));
        prices.put("Ноги полностью", BigDecimal.valueOf(1400));
        prices.put("Бедра/голени", BigDecimal.valueOf(900));
        prices.put("Руки полностью", BigDecimal.valueOf(1100));
        prices.put("Руки до локтя", BigDecimal.valueOf(800));
        prices.put("Комплекс 1 (подмышки + глубокое бикини)", BigDecimal.valueOf(1400));
        prices.put("Комплекс 2 (подмышки + глубокое бикини + ноги полностью)", BigDecimal.valueOf(2400));
        prices.put("Комплекс 3 (подмышки + глубокое бикини + голени/бедра)", BigDecimal.valueOf(2000));
        prices.put("Комплекс 4 (руки до локтя + глубокое бикини + голени/бедра)", BigDecimal.valueOf(2200));
        prices.put("Бикини без боли №1", BigDecimal.valueOf(1800));
        prices.put("Бикини без боли №2", BigDecimal.valueOf(2700));
        prices.put("Бикини без боли №3", BigDecimal.valueOf(2500));
        prices.put("Бикини без боли №4", BigDecimal.valueOf(1900));
        prices.put("Холодный парафин руки/стопы", BigDecimal.valueOf(500));
        return prices;
    }
}
