package com.momyaz.course.service;

import java.util.UUID;

/**
 * Port checked by CourseAccessService to grant active platform subscribers
 * access to published, subscription-eligible courses without direct circular dependency.
 */
public interface SubscriptionEntitlementPort {
    boolean hasActiveSubscription(UUID userId);
}
