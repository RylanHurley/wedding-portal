package com.rylanhurley.weddingportal.link;

import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.Audience;

public record SharedLink(UUID id, String title, String url, Audience audience) {
}
