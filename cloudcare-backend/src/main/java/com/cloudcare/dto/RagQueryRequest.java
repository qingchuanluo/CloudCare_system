package com.cloudcare.dto;

import lombok.Data;

@Data
public class RagQueryRequest {

    private String question;

    private Integer maxResults;
}
