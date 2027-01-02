package com.jopdesign.ui.project;

import java.nio.file.Path;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.notifications.NotificationPopup;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

import com.jopdesign.core.project.JopCopy;

/** Says once a day that a project's copy of jop-spinalhdl is behind, and brings it up to date if it is asked to. */
public class Updates extends AbstractHandler implements IStartup {

	@Override
	public void earlyStartup() {
		look(20_000);
	}

	/** In a while, when Eclipse has started, and without a word if there is no network. */
	public static Job look(long in) {
		Job j = Job.create("Looking for a newer jop-spinalhdl", m -> {
			IProject[] all = ResourcesPlugin.getWorkspace().getRoot().getProjects();
			for (IProject p : all) GitView.show(p);
			if (!JopCopy.looks()) return;
			for (IProject p : all) {
				Path copy = JopCopy.of(p);
				if (copy == null || !JopCopy.due(copy)) continue;
				try {
					JopCopy.fetch(copy, m);
				} catch (CoreException e) {
					continue;
				}
				int behind = JopCopy.behind(copy);
				if (behind > 0) PlatformUI.getWorkbench().getDisplay().asyncExec(() -> says(p, behind));
			}
		});
		j.setSystem(true);
		j.setPriority(Job.DECORATE);
		j.schedule(in);
		return j;
	}

	public static String words(int behind) {
		return behind < 0 ? "follows no other repository" : behind == 0 ? "is up to date" : "is " + behind + (behind == 1 ? " commit" : " commits") + " behind";
	}

	private static void says(IProject project, int behind) {
		NotificationPopup[] it = new NotificationPopup[1];
		it[0] = NotificationPopup.forDisplay(Display.getCurrent()).title("JOP", true).delay(30_000).content(parent -> {
			Composite c = new Composite(parent, SWT.NONE);
			c.setLayout(new GridLayout());
			new Label(c, SWT.WRAP).setText("The jop-spinalhdl of " + project.getName() + " " + words(behind) + ".");
			Link l = new Link(c, SWT.NONE);
			l.setText("<a>Update it</a>");
			l.setLayoutData(new GridData());
			l.addListener(SWT.Selection, e -> {
				it[0].close();
				update(project);
			});
			return c;
		}).build();
		it[0].open();
	}

	/** To what there is now. The next build makes what that changes; here it is asked for. */
	public static Job update(IProject project) {
		Job j = new Job("Updating the jop-spinalhdl of " + project.getName()) {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					Path copy = JopCopy.of(project);
					if (copy == null) return Status.OK_STATUS;
					monitor.beginTask(getName(), IProgressMonitor.UNKNOWN);
					monitor.subTask("Getting what is new");
					JopCopy.update(copy, monitor);
					setName("Making " + project.getName() + " with the new jop-spinalhdl");
					project.build(IncrementalProjectBuilder.FULL_BUILD, monitor);
					return Status.OK_STATUS;
				} catch (CoreException e) {
					return e.getStatus();
				}
			}
		};
		j.setUser(true);
		j.schedule();
		return j;
	}

	/** Update jop-spinalhdl, in the project's menu. */
	@Override
	public Object execute(ExecutionEvent event) {
		if (HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection s && project(s.getFirstElement()) instanceof IProject p) update(p);
		return null;
	}

	private static IProject project(Object o) {
		IResource r = Adapters.adapt(o, IResource.class);
		return r == null ? null : r.getProject();
	}

	/** Whether the project has a copy of its own. */
	public static class Tester extends PropertyTester {
		@Override
		public boolean test(Object receiver, String property, Object[] args, Object expected) {
			IProject p = project(receiver);
			return p != null && JopCopy.of(p) != null;
		}
	}
}
