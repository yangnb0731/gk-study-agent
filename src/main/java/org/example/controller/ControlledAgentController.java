package org.example.controller;

import org.example.dto.agent.ControlledAgentRequest;
import org.example.dto.agent.ControlledAgentResponse;
import org.example.service.ControlledAgentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent")
public class ControlledAgentController {

    private final ControlledAgentService controlledAgentService;

    public ControlledAgentController(ControlledAgentService controlledAgentService) {
        this.controlledAgentService = controlledAgentService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ControlledAgentResponse> chat(@RequestBody ControlledAgentRequest request) {
        return ResponseEntity.ok(controlledAgentService.execute(request));
    }
}
