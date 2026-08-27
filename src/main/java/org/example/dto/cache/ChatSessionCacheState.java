package org.example.dto.cache;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
@Setter
public class ChatSessionCacheState {

    private String sessionId;

    private Long userId;

    private long createTime;

    private long updatedAt;

    private List<Map<String, String>> history = new ArrayList<>();
}
