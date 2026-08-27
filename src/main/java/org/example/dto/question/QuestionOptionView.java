package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class QuestionOptionView {

    private String optionKey;
    private String optionText;
    private boolean correct;
    private Integer sortOrder;
}
