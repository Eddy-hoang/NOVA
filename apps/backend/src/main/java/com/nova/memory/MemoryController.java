package com.nova.memory;

import com.nova.memory.MemoryDtos.CreateMemoryRequest;
import com.nova.memory.MemoryDtos.MemoryItemDto;
import com.nova.memory.MemoryDtos.MemoryListResponse;
import com.nova.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Consented Personal Memory REST API (/api/v1/memory). */
@RestController
@RequestMapping("/api/v1/memory")
public class MemoryController {

    private final MemoryService memoryService;

    public MemoryController(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @GetMapping
    public MemoryListResponse listMemory(Authentication authentication) {
        CurrentUser user = CurrentUser.from(authentication);
        return memoryService.listMemory(user.tenantId(), user.userId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MemoryItemDto createMemory(
            Authentication authentication, @Valid @RequestBody CreateMemoryRequest request) {
        CurrentUser user = CurrentUser.from(authentication);
        return memoryService.createMemory(user.tenantId(), user.userId(), request);
    }

    @DeleteMapping("/{memoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMemory(Authentication authentication, @PathVariable UUID memoryId) {
        CurrentUser user = CurrentUser.from(authentication);
        memoryService.deleteMemory(user.tenantId(), user.userId(), memoryId);
    }
}
