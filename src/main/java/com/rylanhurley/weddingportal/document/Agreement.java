package com.rylanhurley.weddingportal.document;

import java.time.LocalDateTime;
import java.util.UUID;

public record Agreement(UUID personId, int number, String typedName, String email, LocalDateTime agreedAt) {
}
