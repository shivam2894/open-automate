package com.openautomate.dto.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class CreateUserRequest {

    @NotBlank(message = "Email address is required")
    @Email(message = "Valid email address is required")
    @Size(max = 255, message = "Email cannot exceed 255 characters")
    private String email;

    @NotBlank(message = "Full name is required")
    @Size(min = 1, max = 128, message = "Full name must be between 1 and 128 characters")
    private String fullName;

    private boolean admin = false;

    public CreateUserRequest() {}

    public CreateUserRequest(String email, String fullName, boolean admin) {
        this.email = email;
        this.fullName = fullName;
        this.admin = admin;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public boolean isAdmin() {
        return admin;
    }

    public void setAdmin(boolean admin) {
        this.admin = admin;
    }
}
