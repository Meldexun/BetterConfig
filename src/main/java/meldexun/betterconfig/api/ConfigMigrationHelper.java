package meldexun.betterconfig.api;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

import meldexun.betterconfig.api.tree.IConfigCategory;
import meldexun.betterconfig.api.tree.IConfigContext;
import meldexun.betterconfig.api.tree.IConfigElement;
import meldexun.betterconfig.api.tree.IConfigList;
import meldexun.betterconfig.api.tree.IConfigValue;

/**
 * Utility methods to make config migration easier.
 * <p>
 * Except for the methods that throw, category and list parameters may be null, e.g. the result of
 * {@link #findNestedCategory(IConfigCategory, String...)} for a category that doesn't exist in an old file. A null
 * category or list is treated like one that doesn't contain anything.
 */
public class ConfigMigrationHelper {

	private static final Logger LOGGER = LogManager.getLogger("BetterConfig");

	public static <T extends IConfigContext<T>> IConfigCategory<T> renameCategory(IConfigCategory<T> parent, String oldName, String newName) {
		return moveCategory(parent, oldName, parent, newName);
	}

	public static <T extends IConfigContext<T>> IConfigCategory<T> moveCategory(IConfigCategory<T> src, String name, IConfigCategory<T> dst) {
		return moveCategory(src, name, dst, name);
	}

	public static <T extends IConfigContext<T>> IConfigCategory<T> moveCategory(IConfigCategory<T> src, String srcName, IConfigCategory<T> dst, String dstName) {
		Objects.requireNonNull(src);
		Objects.requireNonNull(srcName);
		Objects.requireNonNull(dst);
		Objects.requireNonNull(dstName);
		if (!src.getSubCategories().containsKey(srcName)) {
			throw new IllegalArgumentException("Can't move element because an element with name '" + srcName + "' does not exist in the source category");
		}
		if (src == dst && srcName.equals(dstName)) {
			return src.getSubCategories().get(srcName);
		}
		if (dst.getSubCategories().containsKey(dstName)) {
			throw new IllegalArgumentException("Can't move element because an element with name '" + dstName + "' already exists in the destination category");
		}

		IConfigCategory<T> category = src.getSubCategories().remove(srcName);
		dst.getSubCategories().put(dstName, category);
		return category;
	}

	public static <T extends IConfigContext<T>> IConfigElement<T> renameElement(IConfigCategory<T> parent, String oldName, String newName) {
		return moveElement(parent, oldName, parent, newName);
	}

	public static <T extends IConfigContext<T>> IConfigElement<T> moveElement(IConfigCategory<T> src, String name, IConfigCategory<T> dst) {
		return moveElement(src, name, dst, name);
	}

	public static <T extends IConfigContext<T>> IConfigElement<T> moveElement(IConfigCategory<T> src, String srcName, IConfigCategory<T> dst, String dstName) {
		Objects.requireNonNull(src);
		Objects.requireNonNull(srcName);
		Objects.requireNonNull(dst);
		Objects.requireNonNull(dstName);
		if (!src.getElements().containsKey(srcName)) {
			throw new IllegalArgumentException("Can't move element because an element with name '" + srcName + "' does not exist in the source category");
		}
		if (src == dst && srcName.equals(dstName)) {
			return src.getElements().get(srcName);
		}
		if (dst.getElements().containsKey(dstName)) {
			throw new IllegalArgumentException("Can't move element because an element with name '" + dstName + "' already exists in the destination category");
		}

		IConfigElement<T> element = src.getElements().remove(srcName);
		dst.getElements().put(dstName, element);
		return element;
	}

	// ------------------------------------------------------------------------------------------------
	// Lenient moving and renaming
	// ------------------------------------------------------------------------------------------------

	/**
	 * Like {@link #renameCategory(IConfigCategory, String, String)}, but doesn't throw.
	 *
	 * @return the renamed category, or null if it doesn't exist or the new name is already taken (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> tryRenameCategory(IConfigCategory<T> parent, String oldName, String newName) {
		return tryMoveCategory(parent, oldName, parent, newName);
	}

	/**
	 * Like {@link #moveCategory(IConfigCategory, String, IConfigCategory)}, but doesn't throw.
	 *
	 * @return the moved category, or null if it doesn't exist or the name is already taken in the destination (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> tryMoveCategory(IConfigCategory<T> src, String name, IConfigCategory<T> dst) {
		return tryMoveCategory(src, name, dst, name);
	}

	/**
	 * Like {@link #moveCategory(IConfigCategory, String, IConfigCategory, String)}, but doesn't throw.
	 *
	 * @return the moved category, or null if it doesn't exist or the new name is already taken in the destination (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> tryMoveCategory(@Nullable IConfigCategory<T> src, String srcName, @Nullable IConfigCategory<T> dst, String dstName) {
		if (src == null || dst == null || !src.getSubCategories().containsKey(srcName)) {
			return null;
		}
		if (src != dst || !srcName.equals(dstName)) {
			if (dst.getSubCategories().containsKey(dstName)) {
				LOGGER.warn("Not moving category '{}' to '{}' because a category with that name already exists", srcName, dstName);
				return null;
			}
		}
		return moveCategory(src, srcName, dst, dstName);
	}

	/**
	 * Like {@link #renameElement(IConfigCategory, String, String)}, but doesn't throw.
	 *
	 * @return the renamed element, or null if it doesn't exist or the new name is already taken (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigElement<T> tryRenameElement(IConfigCategory<T> parent, String oldName, String newName) {
		return tryMoveElement(parent, oldName, parent, newName);
	}

	/**
	 * Like {@link #moveElement(IConfigCategory, String, IConfigCategory)}, but doesn't throw.
	 *
	 * @return the moved element, or null if it doesn't exist or the name is already taken in the destination (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigElement<T> tryMoveElement(IConfigCategory<T> src, String name, IConfigCategory<T> dst) {
		return tryMoveElement(src, name, dst, name);
	}

	/**
	 * Like {@link #moveElement(IConfigCategory, String, IConfigCategory, String)}, but doesn't throw.
	 *
	 * @return the moved element, or null if it doesn't exist or the new name is already taken in the destination (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigElement<T> tryMoveElement(@Nullable IConfigCategory<T> src, String srcName, @Nullable IConfigCategory<T> dst, String dstName) {
		if (src == null || dst == null || !src.getElements().containsKey(srcName)) {
			return null;
		}
		if (src != dst || !srcName.equals(dstName)) {
			if (dst.getElements().containsKey(dstName)) {
				LOGGER.warn("Not moving element '{}' to '{}' because an element with that name already exists", srcName, dstName);
				return null;
			}
		}
		return moveElement(src, srcName, dst, dstName);
	}

	/**
	 * Moves several elements into another category, keeping their names. Missing elements are skipped.
	 */
	public static <T extends IConfigContext<T>> void moveElements(IConfigCategory<T> src, IConfigCategory<T> dst, String... names) {
		for (String name : names) {
			tryMoveElement(src, name, dst, name);
		}
	}

	/**
	 * Renames an element or, if there is no element with that name, a sub category.
	 *
	 * @return true if something was renamed
	 */
	public static <T extends IConfigContext<T>> boolean tryRename(@Nullable IConfigCategory<T> parent, String oldName, String newName) {
		if (parent == null) {
			return false;
		}
		if (parent.getElements().containsKey(oldName)) {
			return tryRenameElement(parent, oldName, newName) != null;
		}
		return tryRenameCategory(parent, oldName, newName) != null;
	}

	/**
	 * Renames sub categories whose names only differ in case from one of the given names to that name, e.g.
	 * {@code "item types"} to {@code "Item Types"}. Forge lowercases the names of all categories, including maps, and
	 * BetterConfig with {@link BetterConfig#lowerCaseCategories()} lowercases the names of categories that aren't maps.
	 * Coming from either, this restores the names the current config expects.
	 *
	 * @param names one or more correctly cased category names to match to
	 */
	public static <T extends IConfigContext<T>> void restoreCategoryCase(@Nullable IConfigCategory<T> parent, String... names) {
		if (parent == null) {
			return;
		}
		for (String name : names) {
			if (parent.getSubCategories().containsKey(name)) {
				continue;
			}
			for (String existing : parent.getSubCategories().keySet()) {
				if (existing.equalsIgnoreCase(name)) {
					tryRenameCategory(parent, existing, name);
					break;
				}
			}
		}
	}

	// ------------------------------------------------------------------------------------------------
	// Nested categories
	// ------------------------------------------------------------------------------------------------

	/**
	 * @return the category at the given path of sub category names
	 * @throws IllegalArgumentException if a category of the path doesn't exist
	 */
	public static <T extends IConfigContext<T>> IConfigCategory<T> getNestedCategory(IConfigCategory<T> category, String... categoryNames) {
		for (String categoryName : categoryNames) {
			category = category.getSubCategories().get(categoryName);
			if (category == null) {
				throw new IllegalArgumentException("Can't get category because a category with name '" + categoryName + "' doesn't exist in the given nested path");
			}
		}
		return category;
	}

	/**
	 * @return the category at the given path of sub category names, or null if a category of the path doesn't exist
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> findNestedCategory(@Nullable IConfigCategory<T> category, String... categoryNames) {
		for (String categoryName : categoryNames) {
			if (category == null) {
				return null;
			}
			category = category.getSubCategories().get(categoryName);
			if (category == null) {
				return null;
			}
		}
		return category;
	}

	/**
	 * @return the category at the given path of sub category names, missing categories of the path are created
	 */
	public static <T extends IConfigContext<T>> IConfigCategory<T> getOrCreateNestedCategory(IConfigCategory<T> category, T context, String... categoryNames) {
		for (String categoryName : categoryNames) {
			category = category.getSubCategories().computeIfAbsent(categoryName, k -> context.createCategory());
		}
		return category;
	}

	// ------------------------------------------------------------------------------------------------
	// Values
	// ------------------------------------------------------------------------------------------------

	public static <T extends IConfigContext<T>> IConfigValue<T> createValue(T context, String value) {
		IConfigValue<T> configValue = context.createValue();
		configValue.setValue(value);
		return configValue;
	}

	public static <T extends IConfigContext<T>> IConfigList<T> createList(T context, Iterable<String> values) {
		IConfigList<T> list = context.createList();
		for (String value : values) {
			list.getList().add(createValue(context, value));
		}
		return list;
	}

	/**
	 * @return the value of the element, or the fallback if it doesn't exist or isn't a single value
	 */
	public static <T extends IConfigContext<T>> String getValue(@Nullable IConfigCategory<T> category, String name, String fallback) {
		if (category == null) {
			return fallback;
		}
		IConfigElement<T> element = category.getElements().get(name);
		if (!(element instanceof IConfigValue)) {
			return fallback;
		}
		String value = ((IConfigValue<T>) element).getValue();
		return value != null ? value : fallback;
	}

	/**
	 * @return the values of all single value entries of the list, entries that aren't single values are skipped
	 */
	public static <T extends IConfigContext<T>> List<String> getValues(@Nullable IConfigList<T> list) {
		List<String> values = new ArrayList<>();
		if (list == null) {
			return values;
		}
		for (IConfigElement<T> element : list.getList()) {
			if (element instanceof IConfigValue) {
				String value = ((IConfigValue<T>) element).getValue();
				values.add(value != null ? value : "");
			}
		}
		return values;
	}

	/**
	 * Replaces several single values with one new value. Starting with {@code startValue}, each old value is parsed
	 * and merged into the result, e.g.
	 * {@code mergeValues(category, context, "Max Level", Integer::parseInt, 0, Math::max, "Old Max A", "Old Max B")}.
	 * The old values are removed. Values the parser throws on are skipped with a warning.
	 *
	 * @param newName may be one of the old names
	 * @return the new value, or null if none of the old values exist or an element with the new name already exists (logs a warning)
	 */
	@Nullable
	public static <T extends IConfigContext<T>, V> IConfigValue<T> mergeValues(@Nullable IConfigCategory<T> category, T context, String newName, Function<String, V> parser, V startValue, BinaryOperator<V> merger, String... oldNames) {
		if (category == null) {
			return null;
		}
		List<String> presentNames = new ArrayList<>();
		for (String oldName : oldNames) {
			if (category.getElements().get(oldName) instanceof IConfigValue) {
				presentNames.add(oldName);
			}
		}
		if (presentNames.isEmpty()) {
			return null;
		}
		if (!Arrays.asList(oldNames).contains(newName) && category.getElements().containsKey(newName)) {
			LOGGER.warn("Not merging values into '{}' because an element with that name already exists", newName);
			return null;
		}

		V result = startValue;
		for (String oldName : presentNames) {
			String value = ((IConfigValue<T>) category.getElements().remove(oldName)).getValue();
			try {
				result = merger.apply(result, parser.apply(value != null ? value.trim() : ""));
			} catch (RuntimeException e) {
				LOGGER.warn("Skipping value '{}' of '{}' while merging it into '{}' because it couldn't be parsed", value, oldName, newName);
			}
		}
		IConfigValue<T> merged = createValue(context, String.valueOf(result));
		category.getElements().put(newName, merged);
		return merged;
	}

	/**
	 * Replaces several boolean toggles with one new toggle that is only enabled if all old toggles were enabled.
	 *
	 * @see #mergeValues(IConfigCategory, IConfigContext, String, Function, Object, BinaryOperator, String...)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigValue<T> mergeTogglesAnd(IConfigCategory<T> category, T context, String newName, String... oldNames) {
		return mergeValues(category, context, newName, ConfigMigrationHelper::parseBoolean, true, Boolean::logicalAnd, oldNames);
	}

	/**
	 * Replaces several boolean toggles with one new toggle that is enabled if any of the old toggles were enabled.
	 *
	 * @see #mergeValues(IConfigCategory, IConfigContext, String, Function, Object, BinaryOperator, String...)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigValue<T> mergeTogglesOr(IConfigCategory<T> category, T context, String newName, String... oldNames) {
		return mergeValues(category, context, newName, ConfigMigrationHelper::parseBoolean, true, Boolean::logicalOr, oldNames);
	}

	private static boolean parseBoolean(String s) {
		if (s.equalsIgnoreCase("true")) {
			return true;
		}
		if (s.equalsIgnoreCase("false")) {
			return false;
		}
		throw new IllegalArgumentException("Not a boolean: " + s);
	}

	// ------------------------------------------------------------------------------------------------
	// Changing types
	// ------------------------------------------------------------------------------------------------

	/**
	 * Turns a single value into a list by splitting it, e.g. {@code "a;b;c"} into the entries {@code a}, {@code b} and
	 * {@code c}. Entries are trimmed, empty entries are skipped.
	 *
	 * @return the list, or null if the element doesn't exist. Elements that already are lists are returned unchanged
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigList<T> splitToList(@Nullable IConfigCategory<T> category, String name, String separator, T context) {
		if (category == null) {
			return null;
		}
		IConfigElement<T> element = category.getElements().get(name);
		if (element == null || element instanceof IConfigList) {
			return (IConfigList<T>) element;
		}
		if (!(element instanceof IConfigValue)) {
			LOGGER.warn("Not splitting element '{}' into a list because it isn't a single value", name);
			return null;
		}
		String value = ((IConfigValue<T>) element).getValue();
		List<String> values = new ArrayList<>();
		if (value != null) {
			for (String part : value.split(Pattern.quote(separator))) {
				if (!part.trim().isEmpty()) {
					values.add(part.trim());
				}
			}
		}
		IConfigList<T> list = createList(context, values);
		category.getElements().put(name, list);
		return list;
	}

	/**
	 * Turns a string list with entries like {@code key=value} into a map. Use the value transformer to turn the value
	 * into any {@link IConfigElement} (a list, another map, etc.). Empty entries are skipped, invalid entries are
	 * skipped with a warning.
	 *
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> transformStringListToMap(@Nullable IConfigList<T> oldList, String separator, Function<String, IConfigElement<T>> valueTransformer, T context) {
		if (oldList == null) {
			return null;
		}
		IConfigCategory<T> newMap = context.createCategory();
		for (String line : getValuesWarnOthers(oldList)) {
			Map.Entry<String, String> entry = splitEntryOnce(line, separator);
			if (entry != null) {
				newMap.getElements().put(entry.getKey(), valueTransformer.apply(entry.getValue()));
			}
		}
		return newMap;
	}

	/**
	 * Turns a string list with entries like {@code key=value} into a map of single values. Empty entries are skipped,
	 * invalid entries are skipped with a warning.
	 *
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> transformStringListToPrimitiveMap(@Nullable IConfigList<T> oldList, String separator, T context) {
		return transformStringListToMap(oldList, separator, value -> createValue(context, value), context);
	}

	/**
	 * Turns a string list with entries like {@code key=value, value, value} into a map of lists. Entries with the same
	 * key are merged. Values are trimmed, empty values are skipped. Empty entries are skipped, invalid entries are
	 * skipped with a warning.
	 *
	 * @param keySeparator   separates the key from the values, e.g. {@code "="}
	 * @param valueSeparator separates the values from each other, e.g. {@code ","}
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> transformStringListToMapOfLists(@Nullable IConfigList<T> oldList, String keySeparator, String valueSeparator, T context) {
		if (oldList == null) {
			return null;
		}
		Map<String, List<String>> values = new LinkedHashMap<>();
		for (String line : getValuesWarnOthers(oldList)) {
			Map.Entry<String, String> entry = splitEntryOnce(line, keySeparator);
			if (entry == null) {
				continue;
			}
			List<String> keyValues = values.computeIfAbsent(entry.getKey(), k -> new ArrayList<>());
			for (String value : entry.getValue().split(Pattern.quote(valueSeparator))) {
				if (!value.trim().isEmpty()) {
					keyValues.add(value.trim());
				}
			}
		}

		IConfigCategory<T> newMap = context.createCategory();
		values.forEach((key, keyValues) -> newMap.getElements().put(key, createList(context, keyValues)));
		return newMap;
	}

	/**
	 * Turns a string list with entries like {@code a; b; c} into a list of objects, with one field per part of the
	 * entry. The last field gets the rest of the entry. Parts are trimmed. Empty entries are skipped, entries with
	 * fewer parts than fields are skipped with a warning.
	 *
	 * @param fieldNames the names of the fields, in the order of the parts of the entries
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigList<T> transformStringListToObjectList(@Nullable IConfigList<T> oldList, String separator, T context, String... fieldNames) {
		if (oldList == null) {
			return null;
		}
		IConfigList<T> newList = context.createList();
		for (String line : getValuesWarnOthers(oldList)) {
			if (line.trim().isEmpty()) {
				continue;
			}
			String[] parts = line.split(Pattern.quote(separator), fieldNames.length);
			if (parts.length < fieldNames.length) {
				LOGGER.warn("Skipping entry '{}' while turning a list into a list of objects because it has fewer than {} parts", line, fieldNames.length);
				continue;
			}
			IConfigCategory<T> object = context.createCategory();
			for (int i = 0; i < fieldNames.length; i++) {
				object.getElements().put(fieldNames[i], createValue(context, parts[i].trim()));
			}
			// IConfigCategory isn't an IConfigElement in the api, but the implementation is
			newList.getList().add((IConfigElement<T>) (Object) object);
		}
		return newList;
	}

	/**
	 * Replaces a string list with entries like {@code key=value} with a map of single values, which is how a
	 * {@code Map<String, ?>} field is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist or the map already exists (logs a warning)
	 * @see #transformStringListToPrimitiveMap(IConfigList, String, IConfigContext)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> listToMap(@Nullable IConfigCategory<T> parent, String listName, String separator, String mapName, T context) {
		return listToMap(parent, listName, separator, mapName, value -> createValue(context, value), context);
	}

	/**
	 * Replaces a string list with entries like {@code key=value} with a map, which is how a {@code Map<String, ?>}
	 * field is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist or the map already exists (logs a warning)
	 * @see #transformStringListToMap(IConfigList, String, Function, IConfigContext)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> listToMap(@Nullable IConfigCategory<T> parent, String listName, String separator, String mapName, Function<String, IConfigElement<T>> valueTransformer, T context) {
		IConfigList<T> list = removeListForMap(parent, listName, mapName);
		if (list == null) {
			return null;
		}
		IConfigCategory<T> map = transformStringListToMap(list, separator, valueTransformer, context);
		parent.getSubCategories().put(mapName, map);
		return map;
	}

	/**
	 * Replaces a string list with entries like {@code key=value, value, value} with a map of lists, which is how a
	 * {@code Map<String, List<String>>} field is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist or the map already exists (logs a warning)
	 * @see #transformStringListToMapOfLists(IConfigList, String, String, IConfigContext)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigCategory<T> listToMapOfLists(@Nullable IConfigCategory<T> parent, String listName, String keySeparator, String valueSeparator, String mapName, T context) {
		IConfigList<T> list = removeListForMap(parent, listName, mapName);
		if (list == null) {
			return null;
		}
		IConfigCategory<T> map = transformStringListToMapOfLists(list, keySeparator, valueSeparator, context);
		parent.getSubCategories().put(mapName, map);
		return map;
	}

	/**
	 * Replaces a string list with entries like {@code a; b; c} with a list of objects.
	 *
	 * @param newName the name of the new list, may be the same as the old one
	 * @return the new list, or null if the old list doesn't exist or an element with the new name already exists (logs a warning)
	 * @see #transformStringListToObjectList(IConfigList, String, IConfigContext, String...)
	 */
	@Nullable
	public static <T extends IConfigContext<T>> IConfigList<T> listToObjectList(@Nullable IConfigCategory<T> parent, String listName, String separator, String newName, T context, String... fieldNames) {
		if (parent == null) {
			return null;
		}
		IConfigElement<T> element = parent.getElements().get(listName);
		if (!(element instanceof IConfigList)) {
			return null;
		}
		if (!listName.equals(newName) && parent.getElements().containsKey(newName)) {
			LOGGER.warn("Not turning list '{}' into a list of objects because an element with name '{}' already exists", listName, newName);
			return null;
		}
		parent.getElements().remove(listName);
		IConfigList<T> newList = transformStringListToObjectList((IConfigList<T>) element, separator, context, fieldNames);
		parent.getElements().put(newName, newList);
		return newList;
	}

	@Nullable
	private static <T extends IConfigContext<T>> IConfigList<T> removeListForMap(@Nullable IConfigCategory<T> parent, String listName, String mapName) {
		if (parent == null) {
			return null;
		}
		IConfigElement<T> element = parent.getElements().get(listName);
		if (!(element instanceof IConfigList)) {
			return null;
		}
		if (parent.getSubCategories().containsKey(mapName)) {
			LOGGER.warn("Not turning list '{}' into a map because a category with name '{}' already exists", listName, mapName);
			return null;
		}
		parent.getElements().remove(listName);
		return (IConfigList<T>) element;
	}

	private static <T extends IConfigContext<T>> List<String> getValuesWarnOthers(IConfigList<T> list) {
		for (IConfigElement<T> element : list.getList()) {
			if (!(element instanceof IConfigValue)) {
				LOGGER.warn("Skipping list entry while transforming a list because it isn't a single value");
			}
		}
		return getValues(list);
	}

	/**
	 * @return the trimmed key and value, or null for empty or invalid entries
	 */
	@Nullable
	private static Map.Entry<String, String> splitEntryOnce(String line, String separator) {
		if (line.trim().isEmpty()) {
			return null;
		}
		int split = line.indexOf(separator);
		if (split == -1) {
			LOGGER.warn("Skipping entry '{}' while transforming a list because it doesn't contain '{}'", line, separator);
			return null;
		}
		String key = line.substring(0, split).trim();
		if (key.isEmpty()) {
			LOGGER.warn("Skipping entry '{}' while transforming a list because its key is empty", line);
			return null;
		}
		return new AbstractMap.SimpleImmutableEntry<>(key, line.substring(split + separator.length()).trim());
	}

	// ------------------------------------------------------------------------------------------------
	// Versions
	// ------------------------------------------------------------------------------------------------

	/**
	 * @return true if the file version is older than the given version or the file has no version, with null = oldest
	 */
	public static boolean isOlderThan(@Nullable ArtifactVersion fileVersion, String version) {
		return fileVersion == null || fileVersion.compareTo(new DefaultArtifactVersion(version)) < 0;
	}

}