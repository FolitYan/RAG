package com.fyal.bookhub.rag.internal.ingestion.parser;


import com.fyal.bookhub.rag.internal.model.ParsedBook;

public interface BookParser {

    boolean supports(String fileName);

    ParsedBook parse(byte[] content, String fileName);
}