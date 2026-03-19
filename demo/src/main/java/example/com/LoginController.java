package example.com;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController {
    @FXML private TextField phoneField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;

    private AstudioApp app;

    public void setApp(AstudioApp app) {
        this.app = app;
    }

    @FXML
    private void onLogin() {
        errorLabel.setText("");
        String phone = phoneField.getText().trim();
        String password = passwordField.getText();
        if (phone.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Введите логин/телефон и пароль.");
            return;
        }

        User user = app.getDb().findUserByPhone(phone);
        if (user == null) {
            errorLabel.setText("Пользователь не найден.");
            return;
        }

        String blockMessage = app.getDb().getBlockMessage(user);
        if (blockMessage != null) {
            errorLabel.setText(blockMessage);
            return;
        }

        if (!PasswordUtil.verify(password, user.getPasswordHash())) {
            errorLabel.setText("Неверный пароль.");
            return;
        }

        app.showDashboard(user);
    }

    @FXML
    private void onRegister() {
        app.showRegister();
    }

    @FXML
    private void onForgotPassword() {
        app.showForgotPassword();
    }

    @FXML
    private void onToggleTheme() {
        app.toggleTheme();
    }
}
