package com.femcoders.tico.dto.response;

public record LabelSummary(
    Long id,
    String name,
    String color, 
    Boolean isActive) {

}
