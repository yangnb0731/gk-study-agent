package org.example.dto.agent;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
@Setter
public class ControlledAgentRequest {
    private String question;
    private Long userId = 1L;
    private List<Map<String, String>> history = new ArrayList<>();
}
