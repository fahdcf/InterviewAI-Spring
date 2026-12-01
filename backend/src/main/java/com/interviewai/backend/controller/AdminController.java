package com.interviewai.backend.controller;

import com.interviewai.backend.dto.response.AdminCourse;
import com.interviewai.backend.dto.response.AdminOverview;
import com.interviewai.backend.dto.response.AdminPage;
import com.interviewai.backend.dto.response.AdminUser;
import com.interviewai.backend.service.AdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Routes staff requests to the service that enforces administrative permissions.
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    // Search and paging values are passed to the service unchanged.
    @GetMapping("/users")
    public AdminPage<AdminUser> users(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "") String role,
            @RequestParam(defaultValue = "0") int page) {
        return adminService.users(search, status, role, page);
    }

    @GetMapping("/users/roles")
    public List<String> roles() {
        return adminService.roles();
    }

    @GetMapping("/users/{id}")
    public AdminUser user(@PathVariable int id) {
        return adminService.user(id);
    }

    // Only supplied fields are sent to the account update operation.
    @PatchMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editUser(@PathVariable int id, @Valid @RequestBody UserEdit userEdit) {
        adminService.editUser(id, userEdit.email(), userEdit.role(), userEdit.active());
    }

    // This endpoint clears XP while retaining lesson progress.
    @PostMapping("/users/{id}/xp-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetXp(@PathVariable int id) {
        adminService.reset(id, false);
    }

    // A full reset clears the candidate's learning progress as well as XP.
    @PostMapping("/users/{id}/progress-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetProgress(@PathVariable int id) {
        adminService.reset(id, true);
    }

    @GetMapping("/courses")
    public AdminPage<AdminCourse> courses(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "0") int page) {
        return adminService.courses(search, status, page);
    }

    @GetMapping("/courses/{id}")
    public AdminCourse course(@PathVariable int id) {
        return adminService.course(id);
    }

    @PatchMapping("/courses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editCourse(@PathVariable int id, @Valid @RequestBody CourseStatus courseStatus) {
        adminService.changeCourse(id, courseStatus.status());
    }

    @DeleteMapping("/courses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCourse(@PathVariable int id) {
        adminService.deleteCourse(id);
    }

    // Both administration summary URLs share one service result.
    @GetMapping({"/overview", "/analytics"})
    public AdminOverview overview() {
        return adminService.overview();
    }

    public record UserEdit(
            @Email @Size(max = 255) String email, @Size(max = 50) String role, Boolean active) {}

    public record CourseStatus(@NotBlank String status) {}
}
