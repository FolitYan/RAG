package com.fyal.bookhub.rag.internal;


interface BookParser {

    boolean supports(String fileName);

    ParsedBook parse(byte[] content, String fileName);
}