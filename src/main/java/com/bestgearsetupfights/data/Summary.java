package com.bestgearsetupfights.data;

import java.util.*;
import lombok.Data;

/**
 * Entry in the bundled monster list. The id is an in-game NPC id.
 */
@Data public class Summary{

private int id;
private String name;
/** Every NPC id of this variant; a single-id entry may list only {@link #id}. */
private List<Integer> ids;

public List<Integer> getIds(){return ids==null || ids.isEmpty()?Collections.singletonList(id):ids;}

public String getName(){return name==null?"":name;}

}
