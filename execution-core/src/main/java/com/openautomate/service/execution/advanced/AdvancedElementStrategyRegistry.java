package com.openautomate.service.execution.advanced;

import com.openautomate.model.ActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe registry maintaining and resolving advanced element strategies
 * ordered by strategy priority (ARIA > Native HTML > Semantic DOM > Behavioral).
 */
@Component
public class AdvancedElementStrategyRegistry {

    private static final Logger log = LoggerFactory.getLogger(AdvancedElementStrategyRegistry.class);

    private final Map<ActionType, List<AdvancedElementStrategy>> strategyMap = new ConcurrentHashMap<>();

    public AdvancedElementStrategyRegistry() {
        registerDefaultStrategies();
    }

    @Autowired(required = false)
    public AdvancedElementStrategyRegistry(List<AdvancedElementStrategy> registeredStrategies) {
        registerDefaultStrategies();
        if (registeredStrategies != null) {
            for (AdvancedElementStrategy strategy : registeredStrategies) {
                register(strategy);
            }
        }
    }

    private void registerDefaultStrategies() {
        register(new ComboboxStrategyHandler());
        register(new SliderStrategyHandler());
        register(new ContenteditableStrategyHandler());
        register(new RichTextFormattingHandler());
        register(new CalendarStrategyHandler());
        register(new TableGridStrategyHandler());
        register(new TreeExpandStrategyHandler());
        register(new TreeSelectStrategyHandler());
        register(new VirtualizedListStrategyHandler());
    }

    public void register(AdvancedElementStrategy strategy) {
        if (strategy == null || strategy.getSupportedAction() == null) {
            return;
        }
        List<AdvancedElementStrategy> list = strategyMap.computeIfAbsent(strategy.getSupportedAction(), k -> new CopyOnWriteArrayList<>());
        boolean alreadyPresent = list.stream().anyMatch(s -> s.getClass().equals(strategy.getClass()));
        if (!alreadyPresent) {
            list.add(0, strategy);
            log.debug("Registered advanced element strategy: {} for action {}", strategy.getClass().getSimpleName(), strategy.getSupportedAction());
        }
    }

    /**
     * Resolves the highest-priority strategy capable of handling the action on the target element.
     */
    public Optional<AdvancedElementStrategy> resolveStrategy(ActionType action, ElementClassification classification, StrategyExecutionContext context) {
        List<AdvancedElementStrategy> candidates = strategyMap.get(action);
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }

        return candidates.stream()
                .sorted(Comparator.comparingInt(s -> s.getPriority().getRank()))
                .filter(s -> s.canHandle(classification, context))
                .findFirst();
    }

    public List<AdvancedElementStrategy> getStrategies(ActionType action) {
        List<AdvancedElementStrategy> list = strategyMap.get(action);
        return list != null ? Collections.unmodifiableList(list) : Collections.emptyList();
    }
}
