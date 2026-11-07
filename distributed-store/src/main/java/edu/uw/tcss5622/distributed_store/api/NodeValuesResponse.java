package edu.uw.tcss5622.distributed_store.api;

import java.util.Map;

public record NodeValuesResponse(String nodeId, Map<String, String> values, String error) {

	public NodeValuesResponse {
		values = values == null ? Map.of() : Map.copyOf(values);
	}

	public static NodeValuesResponse available(final String nodeId, final Map<String, String> values) {
		return new NodeValuesResponse(nodeId, values, null);
	}

	public static NodeValuesResponse unavailable(final String nodeId, final String error) {
		return new NodeValuesResponse(nodeId, Map.of(), error);
	}
}
