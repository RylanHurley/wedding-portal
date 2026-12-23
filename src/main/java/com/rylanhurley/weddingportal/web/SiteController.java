package com.rylanhurley.weddingportal.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.site.Site;
import com.rylanhurley.weddingportal.site.SiteService;
import com.rylanhurley.weddingportal.site.SocialNetwork;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Where the planner writes her own public website. */
@Controller
@RequestMapping("/planner/website")
class SiteController {

	private final SiteService site;

	SiteController(SiteService site) {
		this.site = site;
	}

	@GetMapping
	String edit(Model model) {
		model.addAttribute("page", site.get());
		return "planner/website";
	}

	/** If a link looks wrong, nothing is saved and the page comes back with everything she typed. */
	@PostMapping
	String save(@RequestParam @NotBlank @Size(max = 80) String name, @RequestParam @Size(max = 120) String tagline,
			@RequestParam @Size(max = 5000) String about, @RequestParam @Email @Size(max = 254) String email,
			@RequestParam @Size(max = 40) String phone, @RequestParam @Size(max = 300) String instagram,
			@RequestParam @Size(max = 300) String facebook, @RequestParam @Size(max = 300) String tiktok,
			Model model, RedirectAttributes flash) {
		Optional<String> instagramLink = SocialNetwork.INSTAGRAM.link(instagram);
		Optional<String> facebookLink = SocialNetwork.FACEBOOK.link(facebook);
		Optional<String> tiktokLink = SocialNetwork.TIKTOK.link(tiktok);
		List<String> wrong = new ArrayList<>();
		if (instagramLink.isEmpty()) {
			wrong.add("Instagram");
		}
		if (facebookLink.isEmpty()) {
			wrong.add("Facebook");
		}
		if (tiktokLink.isEmpty()) {
			wrong.add("TikTok");
		}
		Site typed = new Site(name.trim(), tagline.trim(), about.trim(), email.trim(), phone.trim(),
				instagramLink.orElse(instagram), facebookLink.orElse(facebook), tiktokLink.orElse(tiktok),
				site.get().photoVersion());
		if (!wrong.isEmpty()) {
			model.addAttribute("page", typed);
			model.addAttribute("problem", "Not saved yet. Check " + String.join(" and ", wrong)
					+ ": use your name there, or paste the link to your page.");
			return "planner/website";
		}
		site.save(typed);
		flash.addFlashAttribute("notice", "Saved. Your website shows it now.");
		return "redirect:/planner/website";
	}

	@PostMapping("/photo")
	String changePhoto(@RequestParam MultipartFile photo, RedirectAttributes flash) throws IOException {
		if (photo.getSize() > FileService.MAX_BYTES) {
			flash.addFlashAttribute("photoProblem", "That photo is over 25 MB. Try a smaller version.");
		}
		else if (site.changePhoto(photo.getResource())) {
			flash.addFlashAttribute("notice", "Your new photo is on the website.");
		}
		else {
			flash.addFlashAttribute("photoProblem", "That file couldn't be opened as a photo. Try a JPEG or PNG.");
		}
		return "redirect:/planner/website";
	}

	@PostMapping("/photo/remove")
	String removePhoto() {
		site.removePhoto();
		return "redirect:/planner/website";
	}
}
