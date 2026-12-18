package com.koonage.servicerequests.auth.dto;

import com.koonage.servicerequests.user.Credentials;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Public registration. There is deliberately no role field: registration always creates a CUSTOMER. */
public record RegisterRequest(
        @Schema(example = "jane.doe@example.com") @NotBlank @Email @Size(max = 254) String email,
        @Schema(example = "Str0ngPassw0rd") @NotBlank
        @Pattern(regexp = Credentials.PASSWORD_PATTERN, message = Credentials.PASSWORD_MESSAGE) String password,
        @Schema(example = "Jane Doe") @NotBlank @Size(max = 120) String fullName) {

    public RegisterRequest {
        email = email == null ? null : email.strip();
        fullName = fullName == null ? null : fullName.strip();
    }

    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + ", password=***, fullName=" + fullName + "]";
    }
}
