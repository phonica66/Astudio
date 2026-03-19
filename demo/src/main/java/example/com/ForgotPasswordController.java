package example.com;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class ForgotPasswordController {
    @FXML private TextField phoneField;
    @FXML private TextField fullNameField;
    @FXML private Label questionLabel;
    @FXML private TextField answerField;
    @FXML private PasswordField newPasswordField;
    @FXML private PasswordField confirmPasswordField;
    @FXML private Label infoLabel;

    private AstudioApp app;

    public void setApp(AstudioApp app) {
        this.app = app;
    }

    @FXML
    private void onPhoneChanged() {
        String phone = phoneField.getText() == null ? "" : phoneField.getText().trim();
        if (phone.isBlank()) {
            questionLabel.setText("Контрольный вопрос: -");
            return;
        }
        User user = app.getDb().findUserByPhone(phone);
        if (user == null) {
            questionLabel.setText("Контрольный вопрос: -");
            return;
        }
        String question = app.getDb().getSecurityQuestionByUserId(user.getId());
        if (question == null || question.isBlank()) {
            questionLabel.setText("Контрольный вопрос: не задан");
        } else {
            questionLabel.setText("Контрольный вопрос: " + question);
        }
    }

    @FXML
    private void onRequestReset() {
        infoLabel.setText("");
        String phone = phoneField.getText() == null ? "" : phoneField.getText().trim();
        String fullName = fullNameField.getText() == null ? "" : fullNameField.getText().trim();
        String answer = answerField.getText() == null ? "" : answerField.getText().trim();
        String newPassword = newPasswordField.getText();
        String confirm = confirmPasswordField.getText();

        if (phone.isBlank() || fullName.isBlank() || answer.isBlank() || newPassword.isBlank() || confirm.isBlank()) {
            infoLabel.setText("Заполните все поля.");
            return;
        }
        if (!newPassword.equals(confirm)) {
            infoLabel.setText("Новые пароли не совпадают.");
            return;
        }
        if (newPassword.length() < 6) {
            infoLabel.setText("Новый пароль должен быть не короче 6 символов.");
            return;
        }

        User user = app.getDb().findUserByPhone(phone);
        if (user == null) {
            infoLabel.setText("Пользователь не найден.");
            return;
        }
        String block = app.getDb().getBlockMessage(user);
        if (block != null) {
            infoLabel.setText(block);
            return;
        }
        if (!normalizeName(user.getFullName()).equals(normalizeName(fullName))) {
            infoLabel.setText("ФИО не совпадает.");
            return;
        }
        if (!app.getDb().verifySecurityAnswer(user.getId(), answer)) {
            infoLabel.setText("Неверный ответ на контрольный вопрос.");
            return;
        }

        boolean ok = app.getDb().updatePasswordByUserId(user.getId(), newPassword);
        if (ok) {
            infoLabel.setText("Пароль изменен. Войдите с новым паролем.");
            answerField.clear();
            newPasswordField.clear();
            confirmPasswordField.clear();
        } else {
            infoLabel.setText("Не удалось изменить пароль.");
        }
    }

    @FXML
    private void onBack() {
        app.showLogin();
    }

    @FXML
    private void onToggleTheme() {
        app.toggleTheme();
    }

    private String normalizeName(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase();
    }
}
