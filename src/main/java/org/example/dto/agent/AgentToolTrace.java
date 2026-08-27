package org.example.dto.agent;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class AgentToolTrace {
    private String toolName;
    private long startedAt;
    private long elapsedMs;
    private boolean success;
    private String summary;
}
