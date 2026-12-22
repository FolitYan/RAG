package com.fyal.bookhub.rag.DTO;

import java.util.List;

public record AskAnswerDto(String answer, List<SearchHitDto> sources) {
}