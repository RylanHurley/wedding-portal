package com.rylanhurley.weddingportal.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.file.SharedFile;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class FileController {

	private static final String FILES = "redirect:/planner/weddings/{weddingId}#files";

	private final FileService files;
	private final PlannerService planner;
	private final MemberService members;

	FileController(FileService files, PlannerService planner, MemberService members) {
		this.files = files;
		this.planner = planner;
		this.members = members;
	}

	@GetMapping("/weddings/{weddingId}/files/{fileId}")
	ResponseEntity<Resource> open(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@PathVariable UUID fileId) {
		members.requireMember(user.personId(), weddingId);
		return send(files.forCouple(weddingId, fileId), weddingId);
	}

	@GetMapping("/planner/weddings/{weddingId}/files/{fileId}")
	ResponseEntity<Resource> openAsPlanner(@PathVariable UUID weddingId, @PathVariable UUID fileId) {
		return send(files.get(weddingId, fileId), weddingId);
	}

	/** Only what the couple can open, so the preview shows it if something isn't shared yet. */
	@GetMapping("/planner/weddings/{weddingId}/preview/files/{fileId}")
	ResponseEntity<Resource> openAsPreview(@PathVariable UUID weddingId, @PathVariable UUID fileId) {
		return send(files.forCouple(weddingId, fileId), weddingId);
	}

	private ResponseEntity<Resource> send(SharedFile file, UUID weddingId) {
		boolean opensInBrowser = file.isImage() || file.contentType().equals(MediaType.APPLICATION_PDF_VALUE);
		var disposition = opensInBrowser ? ContentDisposition.inline() : ContentDisposition.attachment();
		var response = ResponseEntity.ok();
		if (file.isImage()) {
			// The phone may keep a picture, but it asks here first every time, so losing access still works.
			response.cacheControl(CacheControl.noCache().cachePrivate()).eTag(file.uploadedAt().toString());
		}
		return response
				.header(HttpHeaders.CONTENT_DISPOSITION,
						disposition.filename(file.name(), StandardCharsets.UTF_8).build().toString())
				.contentType(MediaType.parseMediaType(file.contentType()))
				.body(new InputStreamResource(files.content(weddingId, file)) {
					@Override
					public long contentLength() {
						return file.size();
					}
				});
	}

	@PostMapping("/planner/weddings/{weddingId}/files")
	String upload(@PathVariable UUID weddingId, @RequestParam MultipartFile file, RedirectAttributes flash)
			throws IOException {
		planner.wedding(weddingId);
		if (isUsable(file, flash)) {
			files.add(weddingId, file.getOriginalFilename(), file.getResource());
			flash.addFlashAttribute("fileNotice", "Uploaded. Only you can see it until you pick who it's for.");
		}
		return FILES;
	}

	@PostMapping("/planner/weddings/{weddingId}/files/{fileId}/replace")
	String replace(@PathVariable UUID weddingId, @PathVariable UUID fileId, @RequestParam MultipartFile file,
			RedirectAttributes flash) throws IOException {
		if (isUsable(file, flash)) {
			files.replace(weddingId, fileId, file.getOriginalFilename(), file.getResource());
			flash.addFlashAttribute("fileNotice", "Replaced. Everyone it's shared with now gets the new one.");
		}
		return FILES;
	}

	@PostMapping("/planner/weddings/{weddingId}/files/{fileId}/share")
	String share(@PathVariable UUID weddingId, @PathVariable UUID fileId, @RequestParam Audience audience) {
		files.share(weddingId, fileId, audience);
		return FILES;
	}

	@PostMapping("/planner/weddings/{weddingId}/files/{fileId}/delete")
	String delete(@PathVariable UUID weddingId, @PathVariable UUID fileId) {
		files.delete(weddingId, fileId);
		return FILES;
	}

	private static boolean isUsable(MultipartFile file, RedirectAttributes flash) {
		if (file.isEmpty()) {
			flash.addFlashAttribute("fileProblem", "That file is empty. Pick another one.");
			return false;
		}
		if (file.getSize() > FileService.MAX_BYTES) {
			flash.addFlashAttribute("fileProblem", "That file is over 25 MB. Try a smaller version.");
			return false;
		}
		return true;
	}
}
