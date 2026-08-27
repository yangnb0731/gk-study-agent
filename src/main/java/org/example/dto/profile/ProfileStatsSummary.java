package org.example.dto.profile;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProfileStatsSummary {

    private Integer totalCount;

    private Integer correctCount;

    private Integer wrongCount;
}
