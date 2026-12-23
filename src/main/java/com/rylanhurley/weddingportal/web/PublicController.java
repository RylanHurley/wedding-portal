package com.rylanhurley.weddingportal.web;

import java.time.Duration;

import com.rylanhurley.weddingportal.site.SiteService;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** The planner's public website, open to everyone. */
@Controller
class PublicController {

	private final SiteService site;

	PublicController(SiteService site) {
		this.site = site;
	}

	@GetMapping("/")
	String site(Model model) {
		model.addAttribute("page", site.get());
		model.addAttribute("address", ServletUriComponentsBuilder.fromCurrentContextPath().toUriString());
		return "site";
	}

	/** Each version of the photo has its own address, so phones can keep it. */
	@GetMapping("/photo")
	ResponseEntity<byte[]> photo() {
		return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG)
				.cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic())
				.body(site.photo().orElseThrow(NotFoundException::new));
	}
}
