package com.deleye.headandheartthing;

public interface UnbanHeadData {
	void headAndHeart$setIds(String ownerId, String killerId);
	String headAndHeart$getOwnerId();
	String headAndHeart$getKillerId();
	void headAndHeart$markReturned();
	boolean headAndHeart$wasReturned();
}
