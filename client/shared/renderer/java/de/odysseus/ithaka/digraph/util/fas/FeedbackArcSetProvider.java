














package de.odysseus.ithaka.digraph.util.fas;

import de.odysseus.ithaka.digraph.Digraph;
import de.odysseus.ithaka.digraph.EdgeWeights;

/**
 * Feedback arc set provider interface.
 */
public interface FeedbackArcSetProvider {
	/**
	 * Calculate feedback arc set.
	 *
	 * @return feedback arc set
	 */
	<V> FeedbackArcSet<V> getFeedbackArcSet(Digraph<V> digraph, EdgeWeights<? super V> weights, FeedbackArcSetPolicy policy);
}
