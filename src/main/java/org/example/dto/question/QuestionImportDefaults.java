package org.example.dto.question;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class QuestionImportDefaults {

    private String sourceType = "real_exam";
    private String subject = "行测";
    private String questionType = "选择题";
    private Integer year;
    private String questionTag;
    private Integer difficulty = 3;
}
