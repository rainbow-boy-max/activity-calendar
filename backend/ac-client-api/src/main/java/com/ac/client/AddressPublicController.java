package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.domain.AddressBook;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/address")
public class AddressPublicController {
  @GetMapping("/regions")
  public ApiResponse<Object> regions() { return ApiResponse.ok(AddressBook.regions()); }
}
