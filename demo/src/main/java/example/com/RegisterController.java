package example.com;

import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class RegisterController {
    @FXML private TextField fullNameField;
    @FXML private TextField phoneField;
    @FXML private PasswordField passwordField;
    @FXML private TextField securityQuestionField;
    @FXML private TextField securityAnswerField;
    @FXML private CheckBox consentCheck;
    @FXML private Label errorLabel;

    private AstudioApp app;

    public void setApp(AstudioApp app) {
        this.app = app;
    }

    @FXML
    private void onSubmit() {
        errorLabel.setText("");
        String fullName = fullNameField.getText().trim();
        String phone = phoneField.getText().trim();
        String password = passwordField.getText();
        String question = securityQuestionField.getText().trim();
        String answer = securityAnswerField.getText().trim();

        if (fullName.isEmpty() || phone.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Заполните ФИО, телефон и пароль.");
            return;
        }
        if (question.isEmpty() || answer.isEmpty()) {
            errorLabel.setText("Заполните контрольный вопрос и ответ.");
            return;
        }
        if (!consentCheck.isSelected()) {
            errorLabel.setText("Необходимо согласие на обработку персональных данных.");
            return;
        }

        String registrationStatus = app.getDb().getRegistrationStatusMessage(phone);
        if (registrationStatus != null) {
            errorLabel.setText(registrationStatus);
            return;
        }

        try {
            app.getDb().createUser(fullName, phone, password, UserRole.USER, question, answer);
            app.showLogin();
        } catch (IllegalStateException ex) {
            errorLabel.setText("Не удалось выполнить регистрацию.");
        }
    }

    @FXML
    private void onBack() {
        app.showLogin();
    }

    @FXML
    private void onOpenStudioInfo() {
        app.openStudioInfo();
    }

    @FXML
    private void onOpenConsent() {
        app.openConsentDoc();
    }

    @FXML
    private void onToggleTheme() {
        app.toggleTheme();
    }
}
