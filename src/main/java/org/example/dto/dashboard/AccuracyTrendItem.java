package org.example.dto.dashboard;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class AccuracyTrendItem {

    private String statDate;

    private Integer totalCount;

    private Integer correctCount;

    private Integer wrongCount;

    private BigDecimal accuracy;
}
