package com.fyal.bookhub.rag.internal.DTO;

import java.util.List;

public record AskAnswerDto(String answer, List<SearchHitDto> sources) {
}