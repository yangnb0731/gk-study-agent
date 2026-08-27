package org.example.dto.agent;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class ControlledAgentResponse {
    private String answer;
    private int toolCallCount;
    private long elapsedMs;
    private List<AgentToolTrace> toolTrace = new ArrayList<>();
}
