package com.rylanhurley.weddingportal.document;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Agreement(UUID personId, int number, String typedName, String email, OffsetDateTime agreedAt) {
}
