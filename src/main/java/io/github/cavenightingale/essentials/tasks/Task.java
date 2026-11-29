package io.github.cavenightingale.essentials.tasks;

import java.util.Map;
import java.util.UUID;

public record Task(UUID id, UUID parent, UUID creator, String creatorName, Details details, Status status,
                   Map<UUID, String> assignees, String reviewNote, boolean archived, long revision) {
	public enum Status {
		OPEN, IN_PROGRESS, IN_REVIEW, DONE
	}

	public record Details(String title, String description, String criteria, long deadline, int priority, boolean claimable) {}

	public Task {
		assignees = Map.copyOf(assignees);
	}

	public Task withDetails(Details details) {
		return new Task(id, parent, creator, creatorName, details, status, assignees, reviewNote, archived, revision + 1);
	}

	public Task withWork(Status status, Map<UUID, String> assignees, String reviewNote) {
		return new Task(id, parent, creator, creatorName, details, status, assignees, reviewNote, archived, revision + 1);
	}

	public Task withArchived(boolean archived) {
		return new Task(id, parent, creator, creatorName, details, status, assignees, reviewNote, archived, revision + 1);
	}

	public boolean isOverdue(long now) {
		return status != Status.DONE && details.deadline() > 0 && details.deadline() <= now;
	}
}
