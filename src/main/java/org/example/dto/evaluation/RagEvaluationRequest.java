package org.example.dto.evaluation;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class RagEvaluationRequest {
    private List<RagEvaluationCase> cases = new ArrayList<>();
}
