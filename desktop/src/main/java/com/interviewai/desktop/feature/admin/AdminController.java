package com.interviewai.desktop.feature.admin;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.AdminApi;
import com.interviewai.desktop.api.AdminApi.Course;
import com.interviewai.desktop.api.AdminApi.User;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Drives the staff dashboard and its permission-based tabs.
public class AdminController extends ScreenController {

    private final AccountSummary accountSummary;
    private final AdminApi adminApi;
    private final AuthApi authApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;

    @FXML private BorderPane page;
    @FXML private Label welcome;
    @FXML private Label status;
    @FXML private TabPane tabs;
    @FXML private Tab overviewTab;
    @FXML private Tab userTab;
    @FXML private Tab courseTab;
    @FXML private Label overview;
    @FXML private LineChart<String, Number> trends;
    @FXML private PieChart interviewTypes;
    @FXML private PieChart languages;
    @FXML private TextField userSearch;
    @FXML private ComboBox<String> statusFilter;
    @FXML private ComboBox<String> roleFilter;
    @FXML private ListView<User> users;
    @FXML private Label userDetails;
    @FXML private TextField userEmail;
    @FXML private ComboBox<String> userRole;
    @FXML private Button userPrevious;
    @FXML private Button userNext;
    @FXML private TextField courseSearch;
    @FXML private ComboBox<String> courseFilter;
    @FXML private ListView<Course> courses;
    @FXML private Label courseDetails;
    @FXML private Button coursePrevious;
    @FXML private Button courseNext;

    private int userPage;
    private int coursePage;

    public AdminController(
            AccountSummary accountSummary,
            AdminApi adminApi,
            AuthApi authApi,
            DesktopNavigator desktopNavigator,
            Executor executor) {
        this.accountSummary = accountSummary;
        this.adminApi = adminApi;
        this.authApi = authApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
    }

    // Configure the tables and available tabs for the signed-in account.
    @FXML
    private void initialize() {
        welcome.setText("Administration · " + accountSummary.getUsername());
        if (!accountSummary.canManageUsers()) {
            tabs.getTabs().remove(userTab);
        }
        if (!accountSummary.canManageCourses()) {
            tabs.getTabs().remove(courseTab);
        }
        if (!accountSummary.canViewAnalytics()) {
            tabs.getTabs().remove(overviewTab);
        }
        statusFilter.getItems().setAll("All", "ACTIVE", "SUSPENDED");
        statusFilter.getSelectionModel().selectFirst();
        roleFilter.getItems().setAll("All");
        roleFilter.getSelectionModel().selectFirst();
        courseFilter.getItems().setAll("All", "ACTIVE", "ARCHIVED", "COMPLETED");
        courseFilter.getSelectionModel().selectFirst();
        users.setCellFactory(
                list ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(User adminUser, boolean empty) {
                                super.updateItem(adminUser, empty);
                                setText(
                                        empty || adminUser == null
                                                ? null
                                                : adminUser.username()
                                                        + (adminUser.active()
                                                                ? ""
                                                                : " (suspended)"));
                            }
                        });
        courses.setCellFactory(
                list ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(Course adminCourse, boolean empty) {
                                super.updateItem(adminCourse, empty);
                                setText(
                                        empty || adminCourse == null
                                                ? null
                                                : adminCourse.title()
                                                        + "  ·  "
                                                        + adminCourse.status());
                            }
                        });
        users.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, previousAdminUser, adminUser) -> showUser(adminUser));
        courses.getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (observable, previousAdminCourse, adminCourse) -> showCourse(adminCourse));
        tabs.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, old, tab) -> refresh());
        refresh();
    }

    @FXML
    private void refresh() {
        Tab tab = tabs.getSelectionModel().getSelectedItem();
        if (tab == overviewTab) {
            run("Loading overview…", adminApi::overview, this::showOverview);
        } else if (tab == userTab) {
            loadUsers(userPage);
        } else if (tab == courseTab) {
            loadCourses(coursePage);
        }
    }

    @FXML
    private void searchUsers() {
        loadUsers(0);
    }

    @FXML
    private void previousUsers() {
        loadUsers(userPage - 1);
    }

    @FXML
    private void nextUsers() {
        loadUsers(userPage + 1);
    }

    // Fetch the requested page and the role options before updating the view.
    private void loadUsers(int requestedPage) {
        String search = userSearch.getText();
        String filter = value(statusFilter);
        String role = value(roleFilter);
        run(
                "Loading users…",
                () ->
                        new UsersAndRoles(
                                adminApi.users(search, filter, role, requestedPage),
                                adminApi.roles()),
                usersAndRoles -> {
                    userPage = usersAndRoles.users().page();
                    users.getItems().setAll(usersAndRoles.users().items());
                    roleFilter.getItems().setAll("All");
                    roleFilter.getItems().addAll(usersAndRoles.roles());
                    roleFilter.setValue(role.isEmpty() ? "All" : role);
                    userRole.getItems()
                            .setAll(
                                    accountSummary.isSuperAdmin()
                                            ? usersAndRoles.roles()
                                            : List.of("CANDIDATE"));
                    userPrevious.setDisable(userPage == 0);
                    userNext.setDisable((userPage + 1) * 20 >= usersAndRoles.users().total());
                    status.setText(usersAndRoles.users().total() + " users matching the search.");
                });
    }

    private void showUser(User adminUser) {
        if (adminUser == null) {
            userDetails.setText("Select a user.");
            userEmail.clear();
            userRole.setValue(null);
            return;
        }
        userDetails.setText(
                String.format(
                        "%s · %s%n%,d XP · %d courses%nJoined %s%nRoles: %s",
                        adminUser.username(),
                        adminUser.active() ? "Active" : "Suspended",
                        adminUser.xp(),
                        adminUser.courseCount(),
                        adminUser.joined(),
                        String.join(", ", adminUser.roles())));
        userEmail.setText(adminUser.email() == null ? "" : adminUser.email());
        userRole.setValue(adminUser.roles().size() == 1 ? adminUser.roles().getFirst() : null);
    }

    // Send an edit for the currently selected user.
    @FXML
    private void saveUser() {
        User adminUser = selectedUser();
        if (adminUser == null) {
            return;
        }
        Map<String, Object> change = new HashMap<>();
        change.put("email", userEmail.getText().strip());
        String role = userRole.getValue();
        if (role != null && !adminUser.roles().equals(List.of(role))) {
            change.put("role", role);
        }
        run(
                "Saving user…",
                () -> {
                    adminApi.updateUser(adminUser.id(), change);
                    return null;
                },
                result -> refresh());
    }

    @FXML
    private void toggleUser() {
        User adminUser = selectedUser();
        if (adminUser == null
                || !confirm(
                        (adminUser.active() ? "Suspend " : "Activate ")
                                + adminUser.username()
                                + "?")) {
            return;
        }
        run(
                "Updating user access…",
                () -> {
                    adminApi.updateUser(adminUser.id(), Map.of("active", !adminUser.active()));
                    return null;
                },
                result -> refresh());
    }

    @FXML
    private void resetXp() {
        reset(false);
    }

    @FXML
    private void resetProgress() {
        reset(true);
    }

    // Ask for confirmation before choosing the requested scope of reset.
    private void reset(boolean all) {
        User adminUser = selectedUser();
        if (adminUser == null
                || !confirm(
                        "Reset "
                                + (all ? "lesson progress and XP" : "XP")
                                + " for "
                                + adminUser.username()
                                + "?")) {
            return;
        }
        run(
                "Resetting progress…",
                () -> {
                    adminApi.reset(adminUser.id(), all);
                    return null;
                },
                result -> refresh());
    }

    private User selectedUser() {
        User adminUser = users.getSelectionModel().getSelectedItem();
        if (adminUser == null) {
            status.setText("Select a user.");
        }
        return adminUser;
    }

    @FXML
    private void searchCourses() {
        loadCourses(0);
    }

    @FXML
    private void previousCourses() {
        loadCourses(coursePage - 1);
    }

    @FXML
    private void nextCourses() {
        loadCourses(coursePage + 1);
    }

    // Search and paging update which courses are displayed.
    private void loadCourses(int requestedPage) {
        String search = courseSearch.getText();
        String filter = value(courseFilter);
        run(
                "Loading courses…",
                () -> adminApi.courses(search, filter, requestedPage),
                loadedCoursePage -> {
                    coursePage = loadedCoursePage.page();
                    courses.getItems().setAll(loadedCoursePage.items());
                    coursePrevious.setDisable(coursePage == 0);
                    courseNext.setDisable((coursePage + 1) * 20 >= loadedCoursePage.total());
                    status.setText(loadedCoursePage.total() + " courses matching the search.");
                });
    }

    private void showCourse(Course adminCourse) {
        if (adminCourse == null) {
            courseDetails.setText("Select a course.");
            return;
        }
        courseDetails.setText(
                String.format(
                        "%s%nOwner: %s%nStatus: %s%n%d of %d chapters completed · %d questions%nCreated %s",
                        adminCourse.title(),
                        adminCourse.owner(),
                        adminCourse.status(),
                        adminCourse.completedChapters(),
                        adminCourse.chapters(),
                        adminCourse.questions(),
                        adminCourse.created()));
    }

    @FXML
    private void archiveCourse() {
        Course adminCourse = selectedCourse();
        if (adminCourse == null) {
            return;
        }
        run(
                "Updating course status…",
                () -> {
                    adminApi.archiveCourse(
                            adminCourse.id(), !"ARCHIVED".equals(adminCourse.status()));
                    return null;
                },
                result -> refresh());
    }

    @FXML
    private void deleteCourse() {
        Course adminCourse = selectedCourse();
        if (adminCourse == null || !confirm("Permanently delete " + adminCourse.title() + "?")) {
            return;
        }
        run(
                "Deleting course…",
                () -> {
                    adminApi.deleteCourse(adminCourse.id());
                    return null;
                },
                result -> refresh());
    }

    private Course selectedCourse() {
        Course adminCourse = courses.getSelectionModel().getSelectedItem();
        if (adminCourse == null) {
            status.setText("Select a course.");
        }
        return adminCourse;
    }

    // Map backend aggregates to the summary and charts.
    private void showOverview(AdminApi.Overview adminOverview) {
        overview.setText(
                String.format(
                        "%d users (%d active)   ·   %d courses (%d completed)%n"
                                + "%d chapters completed   ·   %d questions%n%d answered questions   ·   %,.1f average XP%n"
                                + "Sign-ups — today %d, last 7 days %d, this month %d",
                        adminOverview.users(),
                        adminOverview.activeUsers(),
                        adminOverview.courses(),
                        adminOverview.completedCourses(),
                        adminOverview.completedChapters(),
                        adminOverview.questions(),
                        adminOverview.answeredQuestions(),
                        adminOverview.averageXp(),
                        adminOverview.dailySignups(),
                        adminOverview.weeklySignups(),
                        adminOverview.monthlySignups()));
        trends.getData()
                .setAll(
                        List.of(
                                series("Sign-ups", adminOverview.signupTrend()),
                                series("Active learners", adminOverview.usageTrend())));
        showPie(interviewTypes, adminOverview.interviewTypes());
        showPie(languages, adminOverview.languages());
        status.setText("");
    }

    private XYChart.Series<String, Number> series(String name, Map<String, Long> values) {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName(name);
        values.forEach((date, count) -> series.getData().add(new XYChart.Data<>(date, count)));
        return series;
    }

    private void showPie(PieChart chart, Map<String, Long> values) {
        chart.getData().clear();
        values.forEach((name, count) -> chart.getData().add(new PieChart.Data(name, count)));
    }

    @FXML
    private void profile() {
        desktopNavigator.showProfile(accountSummary);
    }

    @FXML
    private void logout() {
        authApi.logout();
        desktopNavigator.showLogin("You signed out.");
    }

    // The admin must explicitly accept destructive changes.
    private boolean confirm(String message) {
        Alert dialog =
                new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        return dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private String value(ComboBox<String> filter) {
        String selected = filter.getValue();
        return selected == null || "All".equals(selected) ? "" : selected;
    }

    // Updates the screen after a background call returns.
    private <T> void run(String message, Callable<T> work, Consumer<T> success) {
        page.setDisable(true);
        status.setText(message);
        Task<T> task =
                new Task<>() {
                    @Override
                    protected T call() throws Exception {
                        return work.call();
                    }
                };
        task.setOnSucceeded(
                event -> {
                    page.setDisable(false);
                    success.accept(task.getValue());
                });
        task.setOnFailed(
                event -> {
                    page.setDisable(false);
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    status.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not load or save administrative data.");
                });
        submit(task, executor);
    }

    private record UsersAndRoles(AdminApi.UserPage users, List<String> roles) {}
}
