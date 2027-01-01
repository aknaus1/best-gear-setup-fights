package com.bestgearsetupfights.ui;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import static com.bestgearsetupfights.ui.PanelParts.*;

/** Controls and spacing specific to the Fights sidebar. */
final class Sidebar {
/** The narrowest column wrapped text is shown in: a card inside Best Gear Setup's panel. */
static final int WRAP=168;

private Sidebar(){}

static final com.google.gson.JsonObject HELP=com.bestgearsetupfights.data.Names.load("/com/bestgearsetupfights/help.json");
static String tip(String key){return HELP.get(key).getAsString();}

/** A full-width gap this tall in a column. */
static JPanel spacer(int height){return strut(clearPanel(new FlowLayout()),height);}

/** A section heading: bold, in the theme's accent. */
static JPanel heading(String text){
	JLabel header=new JLabel(text);
	header.setFont(FontManager.getRunescapeBoldFont());
	header.setForeground(Theme.color("accent"));
	header.setBorder(new EmptyBorder(8,0,2,0));
	JPanel row=left(header);
	Controls.ownColours(header);
	return row;
}

/** Small grey text that wraps to the width it is given. */
static JPanel note(String text){return left(text(text,ColorScheme.LIGHT_GRAY_COLOR));}

/** Small wrapping text in this colour. */
static JTextArea text(String text,Color color){
	JTextArea area=new JTextArea(text);
	area.setLineWrap(true);
	area.setWrapStyleWord(true);
	area.setEditable(false);
	area.setFocusable(false);
	area.setOpaque(false);
	area.setFont(FontManager.getRunescapeSmallFont());
	area.setForeground(color);
	area.setBorder(new EmptyBorder(2,0,2,0));
	// Wrapped for a narrow column until it is laid out, so its preferred height is never one long line's.
	area.setSize(WRAP,Short.MAX_VALUE);
	return area;
}

/** The component at its own size in the middle of a full-width row. */
static JPanel centred(Component c){
	JPanel row=clearPanel(new FlowLayout(FlowLayout.CENTER,0,0));
	row.add(c);
	row.setAlignmentX(Component.LEFT_ALIGNMENT);
	return row;
}

/** A checkbox shared by the raid and settings cards. */
static JCheckBox check(String key,String text,boolean value,String tip,java.util.function.Consumer<Boolean> onChange){
	JCheckBox box=new JCheckBox(text,value);
	box.setName(key);
	Controls.checkBox(box);
	box.setFont(FontManager.getRunescapeSmallFont());
	box.setForeground(Color.WHITE);
	box.setOpaque(false);
	box.setToolTipText(tip);
	box.addActionListener(e -> onChange.accept(box.isSelected()));
	return box;
}

/** A caption above a full-width control. */
static JPanel captioned(String caption,JComponent control,String tip){
	return field(caption,control,tip,false);
}

/** A label beside a compact control such as a spinner. */
static JPanel inline(String caption,JComponent control,String tip){
	return field(caption,control,tip,true);
}

private static JPanel field(String caption,JComponent control,String tip,boolean inline){
	var row=clearPanel(new BorderLayout(4,inline ? 0 : 2));
	var label=inline ? small(caption,Color.WHITE) : Controls.caption(caption);
	label.setLabelFor(control);
	if(inline) label.setToolTipText(tip);
	control.setToolTipText(tip);
	row.add(label,inline ? BorderLayout.CENTER : BorderLayout.NORTH);
	row.add(control,inline ? BorderLayout.EAST : BorderLayout.CENTER);
	var wrap=clear(row);
	wrap.setBorder(new EmptyBorder(3,0,1,0));
	return wrap;
}

/** A row of a column that lets what holds it show through. */
static JPanel clear(Component c){
	JPanel row=left(c);
	row.setOpaque(false);
	return row;
}

/** A whole-number spinner styled as a field; {@code onChange} hears the values the player sets. */
static JSpinner spinner(String name,int min,int max,int value,java.util.function.IntConsumer onChange){
	JSpinner spinner=new JSpinner(new SpinnerNumberModel(Math.max(min,Math.min(max,value)),min,max,1));
	spinner.setName(name);
	spinner.setEditor(new JSpinner.NumberEditor(spinner,"#"));
	((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(3);
	Controls.field(spinner);
	spinner.addChangeListener(e -> onChange.accept(((Number) spinner.getValue()).intValue()));
	return spinner;
}

/** A drop-down styled as a field, which doesn't take the keyboard. */
static <T> JComboBox<T> combo(String name,List<T> values,T selected){
	JComboBox<T> box=new JComboBox<>();
	values.forEach(box::addItem);
	box.setSelectedItem(selected);
	box.setName(name);
	box.setFocusable(false);
	box.setFont(FontManager.getRunescapeSmallFont());
	Controls.field(box);
	// Sized by the column it is in, not by its longest entry.
	box.setPrototypeDisplayValue(null);
	box.setMinimumSize(new Dimension(0,box.getPreferredSize().height));
	box.setPreferredSize(new Dimension(40,box.getPreferredSize().height));
	return box;
}
}
