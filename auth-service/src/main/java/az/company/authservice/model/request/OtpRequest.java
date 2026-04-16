package az.company.authservice.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class OtpRequest {
    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^\\+994\\d{9}$", message = "Phone must be in format +994XXXXXXXXX")
    private String phoneNumber;
}
