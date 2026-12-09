package com.fyal.bookhub.rag;

import java.util.List;

public record AskAnswerDto(String answer, List<SearchHitDto> sources) {
}