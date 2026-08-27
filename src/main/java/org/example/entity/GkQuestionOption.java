package org.example.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GkQuestionOption {

    private Long id;

    private Long questionId;

    private String optionKey;

    private String optionText;

    private Integer isCorrect;

    private Integer sortOrder;
}
