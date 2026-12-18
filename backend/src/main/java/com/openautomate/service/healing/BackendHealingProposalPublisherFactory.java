package com.openautomate.service.healing;

import com.openautomate.service.execution.healing.HealingProposalPublisher;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Spring factory producing project-scoped {@link BackendHealingProposalPublisher} instances
 * for backend execution runners without holding mutable project state in a singleton.
 */
@Service
public class BackendHealingProposalPublisherFactory {

    private final HealingProposalService healingProposalService;

    public BackendHealingProposalPublisherFactory(HealingProposalService healingProposalService) {
        this.healingProposalService = Objects.requireNonNull(healingProposalService);
    }

    public HealingProposalPublisher forProject(String projectId) {
        return new BackendHealingProposalPublisher(projectId, healingProposalService);
    }
}
