package com.rylanhurley.weddingportal.wedding;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Same answer for "doesn't exist" and "not yours", so nobody can learn which weddings are real. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class NotFoundException extends RuntimeException {
}
