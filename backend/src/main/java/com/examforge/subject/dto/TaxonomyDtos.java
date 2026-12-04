package com.examforge.subject.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Co-located request and response records for subjects, topics, and tags. */
public final class TaxonomyDtos {

    private TaxonomyDtos() {}

    public record SubjectRequest(
            @NotBlank @Size(max = 20) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description) {}

    public record SubjectUpdateRequest(
            @NotBlank @Size(max = 20) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            long version) {}

    public record SubjectResponse(
            Long id,
            String code,
            String name,
            String description,
            long topicCount,
            long questionCount,
            long version) {}

    public record TopicRequest(@NotBlank @Size(max = 120) String name) {}

    public record TopicResponse(Long id, Long subjectId, String name, long questionCount) {}

    public record TagRequest(@NotBlank @Size(max = 50) String name) {}

    public record TagResponse(Long id, String name) {}
}

