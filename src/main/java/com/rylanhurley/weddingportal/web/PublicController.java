package com.rylanhurley.weddingportal.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class PublicController {

	@GetMapping("/")
	String site() {
		return "site";
	}
}
