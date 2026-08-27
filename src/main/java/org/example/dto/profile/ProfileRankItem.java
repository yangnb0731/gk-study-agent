package org.example.dto.profile;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProfileRankItem {

    private String name;

    private Integer totalCount;

    private Integer wrongCount;

    private Integer correctCount;
}
