package com.examforge.question.dto;

import jakarta.validation.constraints.NotBlank;

public record QuestionOptionRequest(@NotBlank String content, boolean correct) {}
