package com.khankiddo.learning.growth;

import com.khankiddo.learning.conversation.NaturalExpressionCriteria;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 短表达积累候选过滤（落库实体适配器）：委托 {@link NaturalExpressionCriteria}。
 */
@Component
public class NaturalExpressionCandidateFilter {

    private final NaturalExpressionCriteria criteria;

    @Autowired
    public NaturalExpressionCandidateFilter(NaturalExpressionCriteria criteria) {
        this.criteria = criteria;
    }

    public NaturalExpressionCandidateFilter(PointDictionary pointDictionary) {
        this(new NaturalExpressionCriteria(pointDictionary));
    }

    public boolean test(ConversationAnalysisItem item) {
        if (ObjectUtils.isEmpty(item)) {
            return false;
        }
        return criteria.isEligible(
                item.getPointId(),
                item.getOriginalSentence(),
                item.getSuggestion(),
                item.getErrorPoint());
    }
}
