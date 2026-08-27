package org.example.service;

import org.example.dto.question.QuestionImportItemResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Runs each question import in an independent transaction. */
@Service
public class QuestionDraftImportService {

    private final QuestionBankService questionBankService;

    public QuestionDraftImportService(QuestionBankService questionBankService) {
        this.questionBankService = questionBankService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public QuestionBankService.ImportOutcome importOne(QuestionMarkdownParser.ParsedQuestionDraft draft) throws Exception {
        return questionBankService.saveQuestionDraftForImport(draft);
    }
}
